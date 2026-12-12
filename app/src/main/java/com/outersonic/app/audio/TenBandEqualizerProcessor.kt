package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteOrder
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import com.outersonic.app.device.OutputDevice
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

@UnstableApi
class TenBandEqualizerProcessor : BaseAudioProcessor() {
    data class Settings(
        val enabled: Boolean = true,
        val gainsDb: List<Float> = List(BAND_COUNT) { 0f },
        val bassDb: Float = 0f,
        val trebleDb: Float = 0f,
        val vocalDb: Float = 0f,
        val preampDb: Float = 0f,
        val autoHeadroomEnabled: Boolean = true
    )

    companion object {
        const val BAND_COUNT = 10
        const val MIN_GAIN_DB = -12f
        const val MAX_GAIN_DB = 12f
        const val MIN_TONE_ENHANCEMENT_DB = -9f
        const val MAX_TONE_ENHANCEMENT_DB = 9f
        const val BASS_SHELF_HZ = 100f
        const val TREBLE_SHELF_HZ = 8_000f
        const val VOCAL_CENTER_HZ = 2_500f
        const val VOCAL_FILTER_Q = 0.85f
        const val MIN_PREAMP_DB = -24f
        const val MAX_PREAMP_DB = 12f
        const val PEAK_LIMITER_CEILING = 0.95f
        const val PEAK_LIMITER_RELEASE_MS = 80f
        const val PARAMETER_SMOOTHING_MS = 20f
        const val AUTO_HEADROOM_MARGIN_DB = 1f
        private const val AUTO_HEADROOM_MIN_DB = -48.0
        private const val HEADROOM_SCAN_POINTS = 256
        val FREQUENCIES_HZ = listOf(
            31.25f, 62.5f, 125f, 250f, 500f,
            1_000f, 2_000f, 4_000f, 8_000f, 16_000f
        )
    }

    private val settings = AtomicReference(Settings())
    private var sampleRate = 0
    private var channelCount = 0
    private var states: Array<Array<FilterState>> = emptyArray()
    private var enhancerStates: Array<Array<FilterState>> = emptyArray()
    private var coefficients = Array(BAND_COUNT) { Biquad.IDENTITY }
    private var smoothedCoefficients = Array(BAND_COUNT) { MutableBiquad(Biquad.IDENTITY) }
    private var activeBands = BooleanArray(BAND_COUNT)
    private var processingBands = BooleanArray(BAND_COUNT)
    private var cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
    private var bassCoefficient = Biquad.IDENTITY
    private var trebleCoefficient = Biquad.IDENTITY
    private var vocalCoefficient = Biquad.IDENTITY
    private var smoothedBassCoefficient = MutableBiquad(Biquad.IDENTITY)
    private var smoothedTrebleCoefficient = MutableBiquad(Biquad.IDENTITY)
    private var smoothedVocalCoefficient = MutableBiquad(Biquad.IDENTITY)
    private var parameterSmoothingAlpha = 0f
    private var targetPreampLinear = 1f
    private var smoothedPreampLinear = 1f
    private var cachedEffectivePreampDb = Float.NaN
    private var bassActive = false
    private var trebleActive = false
    private var vocalActive = false
    private var cachedBassDb = Float.NaN
    private var cachedTrebleDb = Float.NaN
    private var cachedVocalDb = Float.NaN
    private var frameSamples = FloatArray(0)
    private var limiterGain = 1f
    private var limiterReleaseCoefficient = 0f

    @Volatile var autoHeadroomDb: Float = 0f
        private set
    @Volatile var effectivePreampDb: Float = 0f
        private set
    @Volatile var limiterGainReductionDb: Float = 0f
        private set

    @Volatile var hasProcessedAudio: Boolean = false
        private set
    @Volatile var supportsCurrentPcmFormat: Boolean = false
        private set
    @Volatile var processedFrameCount: Long = 0L
        private set

    fun snapshot(): Settings = settings.get()

    fun setEnabled(enabled: Boolean) {
        settings.updateAndGet { it.copy(enabled = enabled) }
    }

    fun setBandGainDb(index: Int, gainDb: Float) {
        require(index in 0 until BAND_COUNT)
        val safeGain = clampFiniteGain(gainDb, MIN_GAIN_DB, MAX_GAIN_DB)
        settings.updateAndGet { old ->
            old.copy(gainsDb = old.gainsDb.toMutableList().also { it[index] = safeGain })
        }
    }

    fun setBassDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        settings.updateAndGet { it.copy(bassDb = safe) }
    }

    fun setTrebleDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        settings.updateAndGet { it.copy(trebleDb = safe) }
    }

    fun setVocalDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
        settings.updateAndGet { it.copy(vocalDb = safe) }
    }

    fun setPreampDb(gainDb: Float) {
        val safe = clampFiniteGain(gainDb, MIN_PREAMP_DB, MAX_PREAMP_DB)
        settings.updateAndGet { it.copy(preampDb = safe) }
    }

    fun setAutoHeadroomEnabled(enabled: Boolean) {
        settings.updateAndGet { it.copy(autoHeadroomEnabled = enabled) }
    }

    fun applyPreset(preset: EqualizerPreset) {
        settings.set(Settings(enabled = true, gainsDb = preset.gainsDb))
    }

    fun applyDeviceProfile(profile: DeviceAudioProfile) {
        settings.set(
            Settings(
                enabled = profile.enabled,
                gainsDb = List(BAND_COUNT) { index ->
                    profile.equalizerGainsDb.getOrNull(index)
                        ?.let { clampFiniteGain(it, MIN_GAIN_DB, MAX_GAIN_DB) } ?: 0f
                },
                bassDb = clampFiniteGain(profile.bassDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
                trebleDb = clampFiniteGain(profile.trebleDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
                vocalDb = clampFiniteGain(profile.vocalDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB),
                preampDb = clampFiniteGain(profile.preampDb, MIN_PREAMP_DB, MAX_PREAMP_DB),
                autoHeadroomEnabled = profile.autoHeadroomEnabled
            )
        )
    }

    fun resetToFlat() {
        settings.set(Settings())
    }

    private fun clampFiniteGain(value: Float, min: Float, max: Float): Float =
        if (value.isFinite()) value.coerceIn(min, max) else 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        hasProcessedAudio = false
        processedFrameCount = 0L
        supportsCurrentPcmFormat =
            inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
                channelCount > 0 && sampleRate > 0

        if (!supportsCurrentPcmFormat) {
            states = emptyArray()
            enhancerStates = emptyArray()
            frameSamples = FloatArray(0)
            smoothedCoefficients = emptyArray()
            processingBands = BooleanArray(0)
            return AudioProcessor.AudioFormat.NOT_SET
        }

        states = Array(channelCount) { Array(BAND_COUNT) { FilterState() } }
        enhancerStates = Array(channelCount) { Array(3) { FilterState() } }
        frameSamples = FloatArray(channelCount)
        processingBands = BooleanArray(BAND_COUNT)
        smoothedCoefficients = Array(BAND_COUNT) { MutableBiquad(Biquad.IDENTITY) }
        parameterSmoothingAlpha = (
            1.0 - exp(-1.0 / (PARAMETER_SMOOTHING_MS.toDouble() / 1_000.0 * sampleRate))
        ).toFloat()
        limiterGain = 1f
        limiterReleaseCoefficient = exp(
            -1.0 / (PEAK_LIMITER_RELEASE_MS.toDouble() / 1_000.0 * sampleRate)
        ).toFloat()
        limiterGainReductionDb = 0f
        coefficients = Array(BAND_COUNT) { Biquad.IDENTITY }
        activeBands = BooleanArray(BAND_COUNT)
        cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
        bassCoefficient = Biquad.IDENTITY
        trebleCoefficient = Biquad.IDENTITY
        vocalCoefficient = Biquad.IDENTITY
        cachedBassDb = Float.NaN
        cachedTrebleDb = Float.NaN
        cachedVocalDb = Float.NaN
        cachedEffectivePreampDb = Float.NaN
        targetPreampLinear = 1f
        smoothedPreampLinear = 1f
        updateCoefficients(settings.get())
        for (band in 0 until BAND_COUNT) {
            smoothedCoefficients[band].set(coefficients[band])
            processingBands[band] = activeBands[band]
        }
        smoothedBassCoefficient.set(bassCoefficient)
        smoothedTrebleCoefficient.set(trebleCoefficient)
        smoothedVocalCoefficient.set(vocalCoefficient)
        smoothedPreampLinear = targetPreampLinear
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val remaining = inputBuffer.remaining()
        val output = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val current = settings.get()
        updateCoefficients(current)

        val frameBytes = channelCount * Short.SIZE_BYTES
        if (!supportsCurrentPcmFormat || frameBytes <= 0) {
            output.put(input)
            output.flip()
            return
        }

        // Master bypass remains bit-exact and resets the previous limiter envelope.
        if (!current.enabled) {
            output.put(input)
            output.flip()
            states.forEach { channel -> channel.forEach { it.reset() } }
            enhancerStates.forEach { channel -> channel.forEach { it.reset() } }
            limiterGain = 1f
            limiterGainReductionDb = 0f
            processedFrameCount += (remaining / frameBytes).toLong()
            hasProcessedAudio = true
            return
        }

        val limiterPcmCeiling = (PEAK_LIMITER_CEILING * Short.MAX_VALUE).toInt()
        while (input.remaining() >= frameBytes) {
            smoothedPreampLinear = smoothValue(
                smoothedPreampLinear,
                targetPreampLinear,
                parameterSmoothingAlpha
            )
            for (band in 0 until BAND_COUNT) {
                smoothedCoefficients[band].smoothToward(
                    coefficients[band],
                    parameterSmoothingAlpha
                )
                processingBands[band] =
                    activeBands[band] || !smoothedCoefficients[band].isIdentity()
            }
            smoothedBassCoefficient.smoothToward(bassCoefficient, parameterSmoothingAlpha)
            smoothedTrebleCoefficient.smoothToward(trebleCoefficient, parameterSmoothingAlpha)
            smoothedVocalCoefficient.smoothToward(vocalCoefficient, parameterSmoothingAlpha)
            val processBass = bassActive || !smoothedBassCoefficient.isIdentity()
            val processTreble = trebleActive || !smoothedTrebleCoefficient.isIdentity()
            val processVocal = vocalActive || !smoothedVocalCoefficient.isIdentity()

            var framePeak = 0f
            for (channel in 0 until channelCount) {
                var sample = input.short.toFloat() / 32768f
                sample *= smoothedPreampLinear
                if (processBass) {
                    sample = enhancerStates[channel][0].process(sample, smoothedBassCoefficient)
                }
                for (band in 0 until BAND_COUNT) {
                    if (processingBands[band]) {
                        sample = states[channel][band].process(sample, smoothedCoefficients[band])
                    }
                }
                if (processVocal) {
                    sample = enhancerStates[channel][1].process(sample, smoothedVocalCoefficient)
                }
                if (processTreble) {
                    sample = enhancerStates[channel][2].process(sample, smoothedTrebleCoefficient)
                }
                frameSamples[channel] = sample
                framePeak = maxOf(framePeak, abs(sample))
            }

            // Linked-channel, instant-attack sample-peak limiter with a smoothed release.
            // This is not an oversampled true-peak limiter.
            val targetGain = if (framePeak > PEAK_LIMITER_CEILING) {
                PEAK_LIMITER_CEILING / framePeak
            } else {
                1f
            }
            limiterGain = if (targetGain < limiterGain) {
                targetGain
            } else {
                1f - (1f - limiterGain) * limiterReleaseCoefficient
            }
            limiterGain = limiterGain.coerceIn(0f, 1f)
            limiterGainReductionDb = if (limiterGain < 1f) {
                (20.0 * log10(limiterGain.toDouble())).toFloat()
            } else {
                0f
            }

            for (channel in 0 until channelCount) {
                val limited = softClip(frameSamples[channel] * limiterGain)
                val pcmScale = if (limited >= 0f) Short.MAX_VALUE.toFloat() else 32768f
                val pcm = (limited * pcmScale).roundToInt()
                    .coerceIn(-limiterPcmCeiling, limiterPcmCeiling)
                output.putShort(pcm.toShort())
            }
        }
        while (input.hasRemaining()) output.put(input.get())
        output.flip()

        processedFrameCount += (remaining / frameBytes).toLong()
        hasProcessedAudio = true
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        hasProcessedAudio = false
        processedFrameCount = 0L
        states.forEach { channel -> channel.forEach { it.reset() } }
        enhancerStates.forEach { channel -> channel.forEach { it.reset() } }
        limiterGain = 1f
        limiterGainReductionDb = 0f
    }

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        states = emptyArray()
        enhancerStates = emptyArray()
        frameSamples = FloatArray(0)
        smoothedCoefficients = emptyArray()
        processingBands = BooleanArray(0)
        smoothedBassCoefficient.set(Biquad.IDENTITY)
        smoothedTrebleCoefficient.set(Biquad.IDENTITY)
        smoothedVocalCoefficient.set(Biquad.IDENTITY)
        parameterSmoothingAlpha = 0f
        targetPreampLinear = 1f
        smoothedPreampLinear = 1f
        cachedEffectivePreampDb = Float.NaN
        limiterGain = 1f
        limiterReleaseCoefficient = 0f
        autoHeadroomDb = 0f
        effectivePreampDb = 0f
        limiterGainReductionDb = 0f
        coefficients = Array(BAND_COUNT) { Biquad.IDENTITY }
        activeBands = BooleanArray(BAND_COUNT)
        cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
        bassCoefficient = Biquad.IDENTITY
        trebleCoefficient = Biquad.IDENTITY
        vocalCoefficient = Biquad.IDENTITY
        bassActive = false
        trebleActive = false
        vocalActive = false
        cachedBassDb = Float.NaN
        cachedTrebleDb = Float.NaN
        cachedVocalDb = Float.NaN
        supportsCurrentPcmFormat = false
        hasProcessedAudio = false
        processedFrameCount = 0L
    }

    private fun updateCoefficients(current: Settings) {
        if (sampleRate <= 0) return
        var coefficientsChanged = false
        for (band in 0 until BAND_COUNT) {
            val gain = if (current.enabled) current.gainsDb[band] else 0f
            if (gain != cachedGains[band]) {
                val next = EqualizerMath.peaking(sampleRate, FREQUENCIES_HZ[band], gain, 1f)
                coefficients[band] = next
                activeBands[band] = abs(gain) >= 0.001f && next != Biquad.IDENTITY
                cachedGains[band] = gain
                coefficientsChanged = true
            }
        }

        val bass = if (current.enabled) current.bassDb else 0f
        if (bass != cachedBassDb) {
            bassCoefficient = EqualizerMath.lowShelf(sampleRate, BASS_SHELF_HZ, bass)
            bassActive = abs(bass) >= 0.001f && bassCoefficient != Biquad.IDENTITY
            cachedBassDb = bass
            coefficientsChanged = true
        }

        val treble = if (current.enabled) current.trebleDb else 0f
        if (treble != cachedTrebleDb) {
            trebleCoefficient = EqualizerMath.highShelf(sampleRate, TREBLE_SHELF_HZ, treble)
            trebleActive = abs(treble) >= 0.001f && trebleCoefficient != Biquad.IDENTITY
            cachedTrebleDb = treble
            coefficientsChanged = true
        }

        val vocal = if (current.enabled) current.vocalDb else 0f
        if (vocal != cachedVocalDb) {
            vocalCoefficient = EqualizerMath.peaking(sampleRate, VOCAL_CENTER_HZ, vocal, VOCAL_FILTER_Q)
            vocalActive = abs(vocal) >= 0.001f && vocalCoefficient != Biquad.IDENTITY
            cachedVocalDb = vocal
            coefficientsChanged = true
        }

        if (coefficientsChanged) autoHeadroomDb = calculateAutoHeadroomDb()
        val nextEffectivePreampDb = if (current.enabled) {
            current.preampDb + if (current.autoHeadroomEnabled) autoHeadroomDb else 0f
        } else {
            0f
        }
        effectivePreampDb = nextEffectivePreampDb
        if (nextEffectivePreampDb != cachedEffectivePreampDb) {
            targetPreampLinear = 10.0.pow(nextEffectivePreampDb.toDouble() / 20.0).toFloat()
            cachedEffectivePreampDb = nextEffectivePreampDb
        }
    }

    private fun smoothValue(current: Float, target: Float, alpha: Float): Float {
        val next = current + (target - current) * alpha
        return if (abs(target - next) <= 0.000001f) target else next
    }

    private fun calculateAutoHeadroomDb(): Float {
        if (sampleRate <= 0) return 0f
        val minFrequency = 20.0
        val maxFrequency = minOf(20_000.0, sampleRate * 0.475)
        if (maxFrequency <= minFrequency) return 0f

        var maximumGainDb = 0.0
        val logRange = ln(maxFrequency / minFrequency)
        for (index in 0..HEADROOM_SCAN_POINTS) {
            val frequency = minFrequency * exp(logRange * index / HEADROOM_SCAN_POINTS)
            var magnitude = 1.0
            if (bassActive) magnitude *= bassCoefficient.magnitudeAt(sampleRate, frequency)
            for (band in 0 until BAND_COUNT) {
                if (activeBands[band]) {
                    magnitude *= coefficients[band].magnitudeAt(sampleRate, frequency)
                }
            }
            if (vocalActive) magnitude *= vocalCoefficient.magnitudeAt(sampleRate, frequency)
            if (trebleActive) magnitude *= trebleCoefficient.magnitudeAt(sampleRate, frequency)

            if (magnitude.isFinite() && magnitude > 0.0) {
                val gainDb = 20.0 * log10(magnitude)
                if (gainDb > maximumGainDb) maximumGainDb = gainDb
            }
        }

        return if (maximumGainDb > 0.05) {
            (-maximumGainDb - AUTO_HEADROOM_MARGIN_DB)
                .coerceAtLeast(AUTO_HEADROOM_MIN_DB)
                .toFloat()
        } else {
            0f
        }
    }

    private fun softClip(value: Float): Float {
        val magnitude = abs(value)
        val threshold = 0.96f
        if (magnitude <= threshold) return value
        val ceiling = 0.999f
        val shaped = threshold + (ceiling - threshold) *
            tanh(((magnitude - threshold) / (ceiling - threshold)).toDouble()).toFloat()
        return if (value < 0f) -shaped else shaped
    }

    private class FilterState {
        private var z1 = 0f
        private var z2 = 0f

        fun process(input: Float, c: MutableBiquad): Float {
            val output = c.b0 * input + z1
            z1 = c.b1 * input - c.a1 * output + z2
            z2 = c.b2 * input - c.a2 * output
            return output
        }

        fun reset() {
            z1 = 0f
            z2 = 0f
        }
    }
}

enum class EqualizerPreset(
    val label: String,
    val description: String,
    val gainsDb: List<Float>
) {
    FLAT("Flat", "Neutral reference", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    BASS_BOOST("Bass+", "More low-end body", listOf(5f, 4f, 3f, 1f, 0f, 0f, 0f, 0f, 0f, 0f)),
    DEEP_BASS("Deep Bass", "Sub-bass weight", listOf(7f, 6f, 4f, 2f, 0f, -1f, -1f, 0f, 0f, 0f)),
    POP("Pop", "Punchy, polished balance", listOf(1f, 2f, 3f, 3f, 1f, 0f, 1f, 2f, 2f, 1f)),
    ROCK("Rock", "Guitar and drum presence", listOf(4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 4f, 3f)),
    JAZZ("Jazz", "Warm mids, smooth highs", listOf(3f, 2f, 1f, 2f, -1f, 0f, 1f, 2f, 3f, 3f)),
    CLASSICAL("Classical", "Open instrumental detail", listOf(3f, 2f, 1f, 0f, 0f, -1f, 0f, 1f, 2f, 3f)),
    ACOUSTIC("Acoustic", "Natural strings and vocals", listOf(1f, 0f, 1f, 2f, 3f, 2f, 1f, 0f, 1f, 1f)),
    VOCAL("Vocal", "Clear voice presence", listOf(-2f, -1f, 0f, 1f, 3f, 4f, 3f, 1f, 0f, -1f)),
    PODCAST("Podcast", "Speech-first clarity", listOf(-2f, -1f, 1f, 2f, 4f, 4f, 2f, 1f, 0f, -1f)),
    BRIGHT("Bright", "Crisp upper detail", listOf(-1f, 0f, 0f, -1f, 0f, 1f, 2f, 3f, 4f, 3f))
}

internal data class Biquad(
    val b0: Float,
    val b1: Float,
    val b2: Float,
    val a1: Float,
    val a2: Float
) {
    fun magnitudeAt(sampleRate: Int, frequencyHz: Double): Double {
        if (sampleRate <= 0) return 1.0
        val omega = 2.0 * PI * frequencyHz / sampleRate
        val cosine = cos(omega)
        val sine = sin(omega)
        val cosine2 = cos(2.0 * omega)
        val sine2 = sin(2.0 * omega)
        val numeratorReal = b0 + b1 * cosine + b2 * cosine2
        val numeratorImaginary = -(b1 * sine + b2 * sine2)
        val denominatorReal = 1.0 + a1 * cosine + a2 * cosine2
        val denominatorImaginary = -(a1 * sine + a2 * sine2)
        val numeratorSquared = numeratorReal * numeratorReal + numeratorImaginary * numeratorImaginary
        val denominatorSquared = denominatorReal * denominatorReal + denominatorImaginary * denominatorImaginary
        if (denominatorSquared < 1e-18) return 1e9
        return sqrt(numeratorSquared / denominatorSquared)
    }

    companion object {
        val IDENTITY = Biquad(1f, 0f, 0f, 0f, 0f)
    }
}

/**
 * Mutable coefficient holder for sample-by-sample smoothing.
 *
 * The denominator coefficients are linearly interpolated only between stable
 * real biquads; the second-order Schur stability region is convex, so this
 * interpolation keeps intermediate filters stable without allocating per sample.
 */
internal class MutableBiquad(initial: Biquad) {
    var b0: Float = initial.b0
        private set
    var b1: Float = initial.b1
        private set
    var b2: Float = initial.b2
        private set
    var a1: Float = initial.a1
        private set
    var a2: Float = initial.a2
        private set

    fun set(source: Biquad) {
        b0 = source.b0
        b1 = source.b1
        b2 = source.b2
        a1 = source.a1
        a2 = source.a2
    }

    fun smoothToward(target: Biquad, alpha: Float) {
        val step = alpha.coerceIn(0f, 1f)
        b0 += (target.b0 - b0) * step
        b1 += (target.b1 - b1) * step
        b2 += (target.b2 - b2) * step
        a1 += (target.a1 - a1) * step
        a2 += (target.a2 - a2) * step

        val largestDifference = maxOf(
            abs(target.b0 - b0),
            abs(target.b1 - b1),
            abs(target.b2 - b2),
            abs(target.a1 - a1),
            abs(target.a2 - a2)
        )
        if (largestDifference <= COEFFICIENT_SNAP_EPSILON) set(target)
    }

    fun isIdentity(): Boolean =
        b0 == 1f && b1 == 0f && b2 == 0f && a1 == 0f && a2 == 0f

    fun isStable(): Boolean =
        a2 > -1f && a2 < 1f &&
            1f + a1 + a2 > 0f &&
            1f - a1 + a2 > 0f

    companion object {
        private const val COEFFICIENT_SNAP_EPSILON = 0.000001f
    }
}

internal object EqualizerMath {
    fun lowShelf(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float = 1f
    ): Biquad = shelf(sampleRate, frequencyHz, gainDb, slope, low = true)

    fun highShelf(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float = 1f
    ): Biquad = shelf(sampleRate, frequencyHz, gainDb, slope, low = false)

    private fun shelf(
        sampleRate: Int,
        frequencyHz: Float,
        gainDb: Float,
        slope: Float,
        low: Boolean
    ): Biquad {
        if (sampleRate <= 0 || slope <= 0f || abs(gainDb) < 0.0001f ||
            frequencyHz <= 0f || frequencyHz >= sampleRate * 0.475f
        ) return Biquad.IDENTITY

        val omega = 2.0 * PI * frequencyHz.toDouble() / sampleRate.toDouble()
        val cosine = cos(omega)
        val sine = sin(omega)
        val amplitude = 10.0.pow(gainDb.toDouble() / 40.0)
        val alpha = sine / 2.0 * kotlin.math.sqrt(
            (amplitude + 1.0 / amplitude) * (1.0 / slope.toDouble() - 1.0) + 2.0
        )
        val beta = 2.0 * kotlin.math.sqrt(amplitude) * alpha

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        if (low) {
            b0 = amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosine + beta)
            b1 = 2.0 * amplitude * ((amplitude - 1.0) - (amplitude + 1.0) * cosine)
            b2 = amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosine - beta)
            a0 = (amplitude + 1.0) + (amplitude - 1.0) * cosine + beta
            a1 = -2.0 * ((amplitude - 1.0) + (amplitude + 1.0) * cosine)
            a2 = (amplitude + 1.0) + (amplitude - 1.0) * cosine - beta
        } else {
            b0 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine + beta)
            b1 = -2.0 * amplitude * ((amplitude - 1.0) + (amplitude + 1.0) * cosine)
            b2 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine - beta)
            a0 = (amplitude + 1.0) - (amplitude - 1.0) * cosine + beta
            a1 = 2.0 * ((amplitude - 1.0) - (amplitude + 1.0) * cosine)
            a2 = (amplitude + 1.0) - (amplitude - 1.0) * cosine - beta
        }

        return Biquad(
            b0 = (b0 / a0).toFloat(),
            b1 = (b1 / a0).toFloat(),
            b2 = (b2 / a0).toFloat(),
            a1 = (a1 / a0).toFloat(),
            a2 = (a2 / a0).toFloat()
        )
    }

    fun peaking(sampleRate: Int, frequencyHz: Float, gainDb: Float, q: Float): Biquad {
        if (sampleRate <= 0 || q <= 0f || abs(gainDb) < 0.0001f ||
            frequencyHz <= 0f || frequencyHz >= sampleRate * 0.475f
        ) return Biquad.IDENTITY

        val omega = 2.0 * PI * frequencyHz.toDouble() / sampleRate.toDouble()
        val alpha = sin(omega) / (2.0 * q.toDouble())
        val a = 10.0.pow(gainDb.toDouble() / 40.0)
        val cosOmega = cos(omega)
        val a0 = 1.0 + alpha / a

        return Biquad(
            b0 = ((1.0 + alpha * a) / a0).toFloat(),
            b1 = ((-2.0 * cosOmega) / a0).toFloat(),
            b2 = ((1.0 - alpha * a) / a0).toFloat(),
            a1 = ((-2.0 * cosOmega) / a0).toFloat(),
            a2 = ((1.0 - alpha / a) / a0).toFloat()
        )
    }
}

@UnstableApi
object OuterSonicAudioEngine {
    @Volatile
    var processor: TenBandEqualizerProcessor? = null
        private set

    @Volatile
    var routedOutputs: List<OutputDevice>? = null
        private set

    @Volatile
    var virtualSurroundProcessor: OsVirtualSurroundProcessor? = null
        private set

    fun updateRoutedOutputs(outputs: List<OutputDevice>?) {
        routedOutputs = outputs?.toList()
    }

    fun attach(processor: TenBandEqualizerProcessor) {
        this.processor = processor
    }

    fun detach(processor: TenBandEqualizerProcessor?) {
        if (this.processor === processor) this.processor = null
    }

    fun attachVirtualSurround(processor: OsVirtualSurroundProcessor) {
        virtualSurroundProcessor = processor
    }

    fun detachVirtualSurround(processor: OsVirtualSurroundProcessor?) {
        if (virtualSurroundProcessor === processor) virtualSurroundProcessor = null
    }
}
