package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteOrder
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

@OptIn(UnstableApi::class)
class TenBandEqualizerProcessor : BaseAudioProcessor() {
    data class Settings(
        val enabled: Boolean = true,
        val gainsDb: List<Float> = List(BAND_COUNT) { 0f }
    )

    companion object {
        const val BAND_COUNT = 10
        const val MIN_GAIN_DB = -12f
        const val MAX_GAIN_DB = 12f
        val FREQUENCIES_HZ = listOf(
            31.25f, 62.5f, 125f, 250f, 500f,
            1_000f, 2_000f, 4_000f, 8_000f, 16_000f
        )
    }

    private val settings = AtomicReference(Settings())
    private var sampleRate = 0
    private var channelCount = 0
    private var states: Array<Array<FilterState>> = emptyArray()
    private var coefficients = Array(BAND_COUNT) { Biquad.IDENTITY }
    private var activeBands = BooleanArray(BAND_COUNT)
    private var cachedGains = FloatArray(BAND_COUNT) { Float.NaN }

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
        val safeGain = gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        settings.updateAndGet { old ->
            old.copy(gainsDb = old.gainsDb.toMutableList().also { it[index] = safeGain })
        }
    }

    fun applyPreset(preset: EqualizerPreset) {
        settings.set(Settings(true, preset.gainsDb))
    }

    fun resetToFlat() {
        settings.set(Settings())
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        supportsCurrentPcmFormat =
            inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
                channelCount > 0 && sampleRate > 0

        if (!supportsCurrentPcmFormat) {
            states = emptyArray()
            return AudioProcessor.AudioFormat.NOT_SET
        }

        states = Array(channelCount) { Array(BAND_COUNT) { FilterState() } }
        coefficients = Array(BAND_COUNT) { Biquad.IDENTITY }
        activeBands = BooleanArray(BAND_COUNT)
        cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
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
                    for (band in 0 until BAND_COUNT) {
                        if (activeBands[band]) {
                            sample = states[channel][band].process(sample, coefficients[band])
                        }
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
        states.forEach { channel -> channel.forEach { it.reset() } }
    }

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        states = emptyArray()
        coefficients = Array(BAND_COUNT) { Biquad.IDENTITY }
        activeBands = BooleanArray(BAND_COUNT)
        cachedGains = FloatArray(BAND_COUNT) { Float.NaN }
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

enum class EqualizerPreset(val label: String, val gainsDb: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    BASS_BOOST("Bass+", listOf(5f, 4f, 3f, 1f, 0f, 0f, 0f, 0f, 0f, 0f)),
    VOCAL("Vocal", listOf(-2f, -1f, 0f, 1f, 3f, 4f, 3f, 1f, 0f, -1f)),
    BRIGHT("Bright", listOf(-1f, 0f, 0f, -1f, 0f, 1f, 2f, 3f, 4f, 3f))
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

object OuterSonicAudioEngine {
    @Volatile
    var processor: TenBandEqualizerProcessor? = null
        private set

    fun attach(processor: TenBandEqualizerProcessor) {
        this.processor = processor
    }

    fun detach(processor: TenBandEqualizerProcessor?) {
        if (this.processor === processor) this.processor = null
    }
}
