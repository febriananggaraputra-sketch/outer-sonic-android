package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Candidate output-tuning profiles for OS ULTRA v1.
 *
 * These bounded starting points are not measured acoustic calibration.
 * General Stereo preserves the original v1 renderer response.
 */
enum class OsUltraOutputProfile(
    val label: String,
    val description: String,
    val maxStereoWidthAddition: Float,
    val maxEarlyReflection: Float
) {
    GENERAL_STEREO(
        label = "General Stereo",
        description = "Original v1 response; neutral starting point for an unknown stereo route.",
        maxStereoWidthAddition = 0.45f,
        maxEarlyReflection = 0.025f
    ),
    HEADPHONES_TWS(
        label = "Headphones / TWS",
        description = "Restrained widening and reduced delayed-side reflection. Generic starting point, not AirPods-specific calibration.",
        maxStereoWidthAddition = 0.38f,
        maxEarlyReflection = 0.012f
    ),
    STEREO_SPEAKERS(
        label = "Stereo Speakers",
        description = "Moderate widening and low reflection for a known stereo-speaker path; not a mono phone-speaker mode.",
        maxStereoWidthAddition = 0.32f,
        maxEarlyReflection = 0.010f
    )
}

/**
 * Conservative stereo virtualization for the Internal Player's PCM16 path.
 *
 * This processor widens only the stereo side signal and adds a very quiet,
 * short delayed-side reflection. Center-panned mono content remains unchanged.
 * It is not an HRTF renderer, head tracker, or multichannel decoder. Unsupported
 * formats are passed through by Media3.
 */
@UnstableApi
class OsVirtualSurroundProcessor : BaseAudioProcessor() {

    data class Settings(
        val enabled: Boolean = false,
        val intensityPercent: Float = DEFAULT_INTENSITY_PERCENT,
        val outputProfile: OsUltraOutputProfile = OsUltraOutputProfile.GENERAL_STEREO
    )

    companion object {
        const val MIN_INTENSITY_PERCENT = 0f
        const val MAX_INTENSITY_PERCENT = 100f
        const val DEFAULT_INTENSITY_PERCENT = 40f

        private const val REQUIRED_CHANNEL_COUNT = 2
        private const val EARLY_REFLECTION_DELAY_MS = 5f
        private const val INTENSITY_SMOOTHING_MS = 20f
        private const val SIDE_LIMITER_CEILING = 0.95f
        private const val SIDE_LIMITER_HOLD_MS = 200f
        private const val SIDE_LIMITER_RELEASE_MS = 400f
        private const val MIN_ACTIVE_INTENSITY = 0.0001f
        private const val EMERGENCY_SOFT_CLIP_THRESHOLD = 0.985f
    }

    private val settings = AtomicReference(Settings())
    private var sampleRate = 0
    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayCursor = 0

    // Audio-thread-owned smoothing and adaptive side-only headroom state.
    private var smoothedIntensity = 0f
    private var smoothedStereoWidthAddition = OsUltraOutputProfile.GENERAL_STEREO.maxStereoWidthAddition
    private var smoothedEarlyReflection = OsUltraOutputProfile.GENERAL_STEREO.maxEarlyReflection
    private var intensitySmoothingAlpha = 0f
    private var sideLimiterGain = 1f
    private var sideLimiterReleaseCoefficient = 0f
    private var sideLimiterHoldFrames = 0
    private var sideLimiterHoldRemainingFrames = 0

    @Volatile
    var sideLimiterGainReductionDb: Float = 0f
        private set

    @Volatile
    var supportsCurrentPcmFormat: Boolean = false
        private set

    @Volatile
    var hasReceivedPcmAudio: Boolean = false
        private set

    @Volatile
    var hasAppliedEffect: Boolean = false
        private set

    @Volatile
    var processedFrameCount: Long = 0L
        private set

    fun snapshot(): Settings = settings.get()

    /**
     * Restores the complete persisted output state as one atomic settings update.
     * This is used when the Internal Player service is recreated.
     */
    fun applySettingsSnapshot(snapshot: Settings) {
        val safeIntensity = snapshot.intensityPercent.takeIf(Float::isFinite)
            ?.coerceIn(MIN_INTENSITY_PERCENT, MAX_INTENSITY_PERCENT)
            ?: DEFAULT_INTENSITY_PERCENT
        val updated = settings.updateAndGet {
            it.copy(
                enabled = snapshot.enabled,
                intensityPercent = safeIntensity,
                outputProfile = snapshot.outputProfile
            )
        }
        hasAppliedEffect = false
        onSettingsChanged?.invoke(updated)
    }

    /** Settings observer used by the playback service for durable user preferences. */
    @Volatile
    var onSettingsChanged: ((Settings) -> Unit)? = null

    fun setEnabled(enabled: Boolean) {
        val updated = settings.updateAndGet { it.copy(enabled = enabled) }
        hasAppliedEffect = false
        onSettingsChanged?.invoke(updated)
    }

    fun setIntensityPercent(intensityPercent: Float) {
        val safeValue = if (intensityPercent.isFinite()) {
            intensityPercent.coerceIn(MIN_INTENSITY_PERCENT, MAX_INTENSITY_PERCENT)
        } else {
            DEFAULT_INTENSITY_PERCENT
        }
        val updated = settings.updateAndGet { it.copy(intensityPercent = safeValue) }
        hasAppliedEffect = false
        onSettingsChanged?.invoke(updated)
    }

    /** Selects a bounded output-tuning candidate; coefficient changes are smoothed on the audio thread. */
    fun setOutputProfile(outputProfile: OsUltraOutputProfile) {
        val updated = settings.updateAndGet { it.copy(outputProfile = outputProfile) }
        hasAppliedEffect = false
        onSettingsChanged?.invoke(updated)
    }

    fun applyDeviceProfile(profile: DeviceAudioProfile) {
        val safeIntensity = profile.surroundIntensityPercent.takeIf(Float::isFinite)
            ?.coerceIn(MIN_INTENSITY_PERCENT, MAX_INTENSITY_PERCENT)
            ?: DEFAULT_INTENSITY_PERCENT
        val updated = settings.updateAndGet {
            it.copy(
                enabled = profile.surroundEnabled,
                intensityPercent = safeIntensity,
                outputProfile = profile.surroundOutputProfile
            )
        }
        hasAppliedEffect = false
        onSettingsChanged?.invoke(updated)
    }

    /**
     * Applies an available Premium stereo scene atomically while preserving the manual output profile.
     * The selected catalogue intensity is only a conservative starting point, not device calibration.
     */
    fun applyPresetScene(preset: EqualizerPreset): Boolean {
        val intensity = preset.osUltraIntensityPercent ?: return false
        if (
            preset.tier != PresetTier.PREMIUM ||
            preset.availability != PresetAvailability.AVAILABLE ||
            "os-ultra-v1-stereo" !in preset.requiredModules ||
            !intensity.isFinite()
        ) {
            return false
        }
        val safeIntensity = intensity.coerceIn(MIN_INTENSITY_PERCENT, MAX_INTENSITY_PERCENT)
        val updated = settings.updateAndGet {
            it.copy(enabled = true, intensityPercent = safeIntensity)
        }
        hasAppliedEffect = false
        onSettingsChanged?.invoke(updated)
        return true
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        sampleRate = inputAudioFormat.sampleRate
        hasReceivedPcmAudio = false
        hasAppliedEffect = false
        processedFrameCount = 0L
        supportsCurrentPcmFormat =
            inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
                inputAudioFormat.channelCount == REQUIRED_CHANNEL_COUNT &&
                sampleRate > 0

        if (!supportsCurrentPcmFormat) {
            delayLeft = FloatArray(0)
            delayRight = FloatArray(0)
            delayCursor = 0
            smoothedIntensity = 0f
            intensitySmoothingAlpha = 0f
            resetSideLimiter()
            return AudioProcessor.AudioFormat.NOT_SET
        }

        val delayFrames = (sampleRate * EARLY_REFLECTION_DELAY_MS / 1_000f)
            .roundToInt()
            .coerceAtLeast(1)
        delayLeft = FloatArray(delayFrames)
        delayRight = FloatArray(delayFrames)
        delayCursor = 0

        val initialSettings = settings.get()
        smoothedIntensity = if (initialSettings.enabled) {
            initialSettings.intensityPercent / MAX_INTENSITY_PERCENT
        } else {
            0f
        }
        smoothedStereoWidthAddition = initialSettings.outputProfile.maxStereoWidthAddition
        smoothedEarlyReflection = initialSettings.outputProfile.maxEarlyReflection
        intensitySmoothingAlpha = (
            1.0 - exp(
                -1.0 / (INTENSITY_SMOOTHING_MS / 1_000.0 * sampleRate)
            )
        ).toFloat()
        sideLimiterReleaseCoefficient = exp(
            -1.0 / (SIDE_LIMITER_RELEASE_MS / 1_000.0 * sampleRate)
        ).toFloat()
        sideLimiterHoldFrames = (
            sampleRate * SIDE_LIMITER_HOLD_MS / 1_000f
        ).roundToInt().coerceAtLeast(1)
        resetSideLimiter()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val remaining = inputBuffer.remaining()
        val output = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        val input = inputBuffer.order(ByteOrder.nativeOrder())

        if (!supportsCurrentPcmFormat || delayLeft.isEmpty()) {
            output.put(input)
            output.flip()
            return
        }

        val current = settings.get()
        val targetIntensity = if (current.enabled) {
            current.intensityPercent / MAX_INTENSITY_PERCENT
        } else {
            0f
        }
        val targetStereoWidthAddition = current.outputProfile.maxStereoWidthAddition
        val targetEarlyReflection = current.outputProfile.maxEarlyReflection

        val frameBytes = REQUIRED_CHANNEL_COUNT * Short.SIZE_BYTES
        var framesProcessed = 0L
        var effectFramesProcessed = false

        while (input.remaining() >= frameBytes) {
            val leftShort = input.short
            val rightShort = input.short
            val left = leftShort.toFloat() / 32768f
            val right = rightShort.toFloat() / 32768f

            val delayedLeft = delayLeft[delayCursor]
            val delayedRight = delayRight[delayCursor]
            delayLeft[delayCursor] = left
            delayRight[delayCursor] = right
            delayCursor++
            if (delayCursor == delayLeft.size) delayCursor = 0

            val nextIntensity = smoothedIntensity +
                (targetIntensity - smoothedIntensity) * intensitySmoothingAlpha
            smoothedIntensity = if (abs(targetIntensity - nextIntensity) <= 0.0001f) {
                targetIntensity
            } else {
                nextIntensity
            }
            smoothedStereoWidthAddition +=
                (targetStereoWidthAddition - smoothedStereoWidthAddition) * intensitySmoothingAlpha
            smoothedEarlyReflection +=
                (targetEarlyReflection - smoothedEarlyReflection) * intensitySmoothingAlpha
            val intensity = smoothedIntensity.coerceIn(0f, 1f)

            if (intensity > MIN_ACTIVE_INTENSITY) {
                effectFramesProcessed = true
                val stereoWidth = 1f + smoothedStereoWidthAddition * intensity
                val reflection = smoothedEarlyReflection * intensity
                val mid = (left + right) * 0.5f
                val side = (left - right) * 0.5f
                val delayedSide = (delayedLeft - delayedRight) * 0.5f
                val wideSide = side * stereoWidth + delayedSide * reflection

                // Keep the mono/mid component linear. Adapt only the widened side
                // to the headroom left by the mid sample, then use a linked stereo
                // side-gain envelope so left/right phase and balance stay coherent.
                val availableSidePeak = (SIDE_LIMITER_CEILING - abs(mid)).coerceAtLeast(0f)
                val wideSidePeak = abs(wideSide)
                val targetLimiterGain = if (
                    wideSidePeak > availableSidePeak && wideSidePeak > 0.0000001f
                ) {
                    availableSidePeak / wideSidePeak
                } else {
                    1f
                }

                sideLimiterGain = when {
                    targetLimiterGain < sideLimiterGain -> {
                        sideLimiterHoldRemainingFrames = sideLimiterHoldFrames
                        targetLimiterGain
                    }
                    sideLimiterHoldRemainingFrames > 0 -> {
                        sideLimiterHoldRemainingFrames--
                        sideLimiterGain
                    }
                    else -> minOf(
                        targetLimiterGain,
                        1f - (1f - sideLimiterGain) * sideLimiterReleaseCoefficient
                    )
                }.coerceIn(0f, 1f)
                val limitedSide = wideSide * sideLimiterGain
                // A centered mono frame with no pending side reflection has
                // no spatial component. Preserve it bit-exactly, including peaks.
                when {
                    leftShort == rightShort && delayedSide == 0f -> {
                        output.putShort(leftShort)
                        output.putShort(rightShort)
                    }
                    limitedSide == 0f -> {
                        // No side headroom remains. Preserve the existing mid,
                        // even when it is already above the spatial sample ceiling.
                        val centerSample = toPcm16(mid)
                        output.putShort(centerSample)
                        output.putShort(centerSample)
                    }
                    else -> {
                        val outputLeft = mid + limitedSide
                        val outputRight = mid - limitedSide
                        output.putShort(toPcm16(softClip(outputLeft)))
                        output.putShort(toPcm16(softClip(outputRight)))
                    }
                }
            } else {
                // Fade to a bit-exact bypass, then clear the spatial limiter envelope.
                sideLimiterGain = 1f
                sideLimiterHoldRemainingFrames = 0
                output.putShort(leftShort)
                output.putShort(rightShort)
            }
            framesProcessed++
        }

        while (input.hasRemaining()) output.put(input.get())
        output.flip()

        if (framesProcessed > 0L) {
            sideLimiterGainReductionDb = if (sideLimiterGain < 1f) {
                (20.0 * log10(sideLimiterGain.coerceAtLeast(0.000001f).toDouble())).toFloat()
            } else {
                0f
            }
            processedFrameCount += framesProcessed
            hasReceivedPcmAudio = true
            if (effectFramesProcessed) {
                hasAppliedEffect = true
            } else if (targetIntensity <= MIN_ACTIVE_INTENSITY) {
                hasAppliedEffect = false
            }
        }
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        delayLeft.fill(0f)
        delayRight.fill(0f)
        delayCursor = 0
        val current = settings.get()
        smoothedIntensity = if (current.enabled) {
            current.intensityPercent / MAX_INTENSITY_PERCENT
        } else {
            0f
        }
        smoothedStereoWidthAddition = current.outputProfile.maxStereoWidthAddition
        smoothedEarlyReflection = current.outputProfile.maxEarlyReflection
        resetSideLimiter()
        hasReceivedPcmAudio = false
        hasAppliedEffect = false
    }

    override fun onReset() {
        sampleRate = 0
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        delayCursor = 0
        smoothedIntensity = 0f
        smoothedStereoWidthAddition = OsUltraOutputProfile.GENERAL_STEREO.maxStereoWidthAddition
        smoothedEarlyReflection = OsUltraOutputProfile.GENERAL_STEREO.maxEarlyReflection
        intensitySmoothingAlpha = 0f
        sideLimiterReleaseCoefficient = 0f
        sideLimiterHoldFrames = 0
        resetSideLimiter()
        supportsCurrentPcmFormat = false
        hasReceivedPcmAudio = false
        hasAppliedEffect = false
        processedFrameCount = 0L
    }

    private fun resetSideLimiter() {
        sideLimiterGain = 1f
        sideLimiterHoldRemainingFrames = 0
        sideLimiterGainReductionDb = 0f
    }

    private fun toPcm16(sample: Float): Short = (sample * 32768f)
        .roundToInt()
        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        .toShort()

    private fun softClip(value: Float): Float {
        val magnitude = abs(value)
        // Emergency guard only. The side-headroom stage should keep normal PCM16
        // output below this point; this is not the primary level-control mechanism.
        val threshold = EMERGENCY_SOFT_CLIP_THRESHOLD
        if (magnitude <= threshold) return value

        val ceiling = 0.995f
        val shaped = threshold + (ceiling - threshold) *
            tanh(((magnitude - threshold) / (ceiling - threshold)).toDouble()).toFloat()
        return if (value < 0f) -shaped else shaped
    }
}
