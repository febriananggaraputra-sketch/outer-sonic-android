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

@UnstableApi
class TenBandEqualizerProcessor : BaseAudioProcessor() {
    data class Settings(
        val enabled: Boolean = true,
        val gainsDb: List<Float> = List(BAND_COUNT) { 0f },
        val bassDb: Float = 0f,
        val trebleDb: Float = 0f,
        val vocalDb: Float = 0f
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
    private var activeBands = BooleanArray(BAND_COUNT)
    private var cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
    private var bassCoefficient = Biquad.IDENTITY
    private var trebleCoefficient = Biquad.IDENTITY
    private var vocalCoefficient = Biquad.IDENTITY
    private var bassActive = false
    private var trebleActive = false
    private var vocalActive = false
    private var cachedBassDb = Float.NaN
    private var cachedTrebleDb = Float.NaN
    private var cachedVocalDb = Float.NaN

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
                vocalDb = clampFiniteGain(profile.vocalDb, MIN_TONE_ENHANCEMENT_DB, MAX_TONE_ENHANCEMENT_DB)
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
            return AudioProcessor.AudioFormat.NOT_SET
        }

        states = Array(channelCount) { Array(BAND_COUNT) { FilterState() } }
        enhancerStates = Array(channelCount) { Array(3) { FilterState() } }
        coefficients = Array(BAND_COUNT) { Biquad.IDENTITY }
        activeBands = BooleanArray(BAND_COUNT)
        cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
        bassCoefficient = Biquad.IDENTITY
        trebleCoefficient = Biquad.IDENTITY
        vocalCoefficient = Biquad.IDENTITY
        cachedBassDb = Float.NaN
        cachedTrebleDb = Float.NaN
        cachedVocalDb = Float.NaN
        updateCoefficients(settings.get())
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

        while (input.remaining() >= frameBytes) {
            for (channel in 0 until channelCount) {
                var sample = input.short.toFloat() / 32768f
                if (current.enabled) {
                    if (bassActive) {
                        sample = enhancerStates[channel][0].process(sample, bassCoefficient)
                    }
                    for (band in 0 until BAND_COUNT) {
                        if (activeBands[band]) {
                            sample = states[channel][band].process(sample, coefficients[band])
                        }
                    }
                    if (vocalActive) {
                        sample = enhancerStates[channel][1].process(sample, vocalCoefficient)
                    }
                    if (trebleActive) {
                        sample = enhancerStates[channel][2].process(sample, trebleCoefficient)
                    }
                    sample = softClip(sample)
                }
                val pcm = (sample * 32768f).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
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
    }

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        states = emptyArray()
        enhancerStates = emptyArray()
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
        for (band in 0 until BAND_COUNT) {
            val gain = if (current.enabled) current.gainsDb[band] else 0f
            if (gain != cachedGains[band]) {
                val next = EqualizerMath.peaking(sampleRate, FREQUENCIES_HZ[band], gain, 1f)
                coefficients[band] = next
                activeBands[band] = abs(gain) >= 0.001f && next != Biquad.IDENTITY
                cachedGains[band] = gain
            }
        }

        val bass = if (current.enabled) current.bassDb else 0f
        if (bass != cachedBassDb) {
            bassCoefficient = EqualizerMath.lowShelf(sampleRate, BASS_SHELF_HZ, bass)
            bassActive = abs(bass) >= 0.001f && bassCoefficient != Biquad.IDENTITY
            cachedBassDb = bass
        }

        val treble = if (current.enabled) current.trebleDb else 0f
        if (treble != cachedTrebleDb) {
            trebleCoefficient = EqualizerMath.highShelf(sampleRate, TREBLE_SHELF_HZ, treble)
            trebleActive = abs(treble) >= 0.001f && trebleCoefficient != Biquad.IDENTITY
            cachedTrebleDb = treble
        }

        val vocal = if (current.enabled) current.vocalDb else 0f
        if (vocal != cachedVocalDb) {
            vocalCoefficient = EqualizerMath.peaking(sampleRate, VOCAL_CENTER_HZ, vocal, VOCAL_FILTER_Q)
            vocalActive = abs(vocal) >= 0.001f && vocalCoefficient != Biquad.IDENTITY
            cachedVocalDb = vocal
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

        fun process(input: Float, c: Biquad): Float {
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
    companion object {
        val IDENTITY = Biquad(1f, 0f, 0f, 0f, 0f)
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
