package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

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
        val intensityPercent: Float = DEFAULT_INTENSITY_PERCENT
    )

    companion object {
        const val MIN_INTENSITY_PERCENT = 0f
        const val MAX_INTENSITY_PERCENT = 100f
        const val DEFAULT_INTENSITY_PERCENT = 40f

        private const val REQUIRED_CHANNEL_COUNT = 2
        private const val EARLY_REFLECTION_DELAY_MS = 5f
        private const val MAX_STEREO_WIDTH_ADDITION = 0.45f
        private const val MAX_EARLY_REFLECTION = 0.025f
    }

    private val settings = AtomicReference(Settings())
    private var sampleRate = 0
    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayCursor = 0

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

    fun applyDeviceProfile(profile: DeviceAudioProfile) {
        setEnabled(profile.surroundEnabled)
        setIntensityPercent(profile.surroundIntensityPercent)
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
            return AudioProcessor.AudioFormat.NOT_SET
        }

        val delayFrames = (sampleRate * EARLY_REFLECTION_DELAY_MS / 1_000f)
            .roundToInt()
            .coerceAtLeast(1)
        delayLeft = FloatArray(delayFrames)
        delayRight = FloatArray(delayFrames)
        delayCursor = 0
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
        val intensity = current.intensityPercent / MAX_INTENSITY_PERCENT
        val active = current.enabled && intensity > 0.0001f
        val stereoWidth = 1f + MAX_STEREO_WIDTH_ADDITION * intensity
        val reflection = MAX_EARLY_REFLECTION * intensity

        val frameBytes = REQUIRED_CHANNEL_COUNT * Short.SIZE_BYTES
        var framesProcessed = 0L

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

            if (active) {
                val mid = (left + right) * 0.5f
                val side = (left - right) * 0.5f
                val delayedSide = (delayedLeft - delayedRight) * 0.5f
                val wideSide = side * stereoWidth + delayedSide * reflection

                // A centered mono frame with no pending side reflection has
                // no spatial component. Preserve it bit-exactly, including peaks.
                if (leftShort == rightShort && delayedSide == 0f) {
                    output.putShort(leftShort)
                    output.putShort(rightShort)
                } else {
                    val outputLeft = mid + wideSide
                    val outputRight = mid - wideSide

                    output.putShort(toPcm16(softClip(outputLeft)))
                    output.putShort(toPcm16(softClip(outputRight)))
                }
            } else {
                // Preserve exact PCM values while the effect is bypassed.
                output.putShort(leftShort)
                output.putShort(rightShort)
            }
            framesProcessed++
        }

        while (input.hasRemaining()) output.put(input.get())
        output.flip()

        if (framesProcessed > 0L) {
            processedFrameCount += framesProcessed
            hasReceivedPcmAudio = true
            if (active) hasAppliedEffect = true
        }
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        delayLeft.fill(0f)
        delayRight.fill(0f)
        delayCursor = 0
        hasReceivedPcmAudio = false
        hasAppliedEffect = false
    }

    override fun onReset() {
        sampleRate = 0
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        delayCursor = 0
        supportsCurrentPcmFormat = false
        hasReceivedPcmAudio = false
        hasAppliedEffect = false
        processedFrameCount = 0L
    }

    private fun toPcm16(sample: Float): Short = (sample * 32768f)
        .roundToInt()
        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        .toShort()

    private fun softClip(value: Float): Float {
        val magnitude = abs(value)
        val threshold = 0.92f
        if (magnitude <= threshold) return value

        val ceiling = 0.995f
        val shaped = threshold + (ceiling - threshold) *
            tanh(((magnitude - threshold) / (ceiling - threshold)).toDouble()).toFloat()
        return if (value < 0f) -shaped else shaped
    }
}
