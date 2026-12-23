package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Experimental streaming linked-stereo true-peak limiter for OS ULTRA PCM16.
 *
 * It buffers ten future frames, uses the existing 4x FIR meter to build a
 * local linked-stereo detector window, and applies one gain to both channels.
 * It is deliberately not attached to the Internal Player until stream-boundary,
 * distortion, latency and physical-device gates have passed.
 *
 * Supported input is 48 kHz, stereo, signed PCM16 only. Other formats are
 * advertised as unsupported so Media3 can pass them through unchanged.
 */
@UnstableApi
class TruePeakLimiterAudioProcessor(
    val truePeakCeiling: Float = DEFAULT_TRUE_PEAK_CEILING,
    val releaseMs: Float = DEFAULT_RELEASE_MS,
    initiallyEnabled: Boolean = true,
    /** Provisional reserve characterized against deterministic 16x test-only stress fixtures. */
    val truePeakGuardFactor: Float = DEFAULT_TRUE_PEAK_GUARD_FACTOR
) : BaseAudioProcessor() {

    companion object {
        const val SAMPLE_RATE_HZ = OversampledTruePeakMeter.SUPPORTED_SAMPLE_RATE_HZ
        const val CHANNEL_COUNT = 2
        const val DEFAULT_TRUE_PEAK_CEILING = 0.92f
        const val DEFAULT_RELEASE_MS = 100f
        const val DEFAULT_TRUE_PEAK_GUARD_FACTOR = 0.89f
        const val LOOK_AHEAD_FRAMES = 10
        const val DEFAULT_DETECTOR_WINDOW_FIRST_OFFSET = 3
        const val DEFAULT_DETECTOR_WINDOW_LAST_OFFSET = LOOK_AHEAD_FRAMES

        private const val BYTES_PER_FRAME = CHANNEL_COUNT * Short.SIZE_BYTES
        private const val SAMPLE_RING_FRAMES = LOOK_AHEAD_FRAMES + 1
        private const val PEAK_RING_FRAMES = 16
        private const val TRUE_PEAK_SAFETY_MARGIN = 0.99f
    }

    @Volatile
    private var enabled = initiallyEnabled

    // Defaults preserve the legacy detector window. Non-default ranges are
    // reachable only through the internal test constructor below.
    private var detectorWindowFirstOffset = DEFAULT_DETECTOR_WINDOW_FIRST_OFFSET
    private var detectorWindowLastOffset = DEFAULT_DETECTOR_WINDOW_LAST_OFFSET

    @Volatile
    var supportsCurrentPcmFormat: Boolean = false
        private set

    @Volatile
    var hasProcessedAudio: Boolean = false
        private set

    @Volatile
    var processedFrameCount: Long = 0L
        private set

    /** Highest gain reduction applied since the last flush, expressed as positive dB. */
    @Volatile
    var maximumGainReductionDb: Float = 0f
        private set

    private var sampleRing = FloatArray(0)
    private var peakRing = FloatArray(0)
    private var truePeakMeter: OversampledTruePeakMeter? = null

    private var sampleWriteSlot = 0
    private var sampleReadSlot = 0
    private var peakWriteSlot = 0
    private var bufferedSampleFrames = 0
    private var framesSeen = 0L
    private var framesEmitted = 0L

    private var currentGain = 1f
    private var minimumGain = 1f
    private var releaseCoefficient = 0f

    init {
        require(truePeakCeiling.isFinite() && truePeakCeiling > 0f && truePeakCeiling < 1f) {
            "True-peak ceiling must be finite and strictly between zero and full scale."
        }
        require(releaseMs.isFinite() && releaseMs > 0f) {
            "Release time must be finite and greater than zero."
        }
        require(truePeakGuardFactor.isFinite() && truePeakGuardFactor > 0f && truePeakGuardFactor <= 1f) {
            "True-peak guard factor must be finite and in the range (0, 1]."
        }
    }

    /** Internal-only constructor for deterministic detector-window characterization. */
    internal constructor(
        truePeakCeiling: Float,
        releaseMs: Float,
        initiallyEnabled: Boolean,
        truePeakGuardFactor: Float,
        detectorWindowFirstOffset: Int,
        detectorWindowLastOffset: Int
    ) : this(truePeakCeiling, releaseMs, initiallyEnabled, truePeakGuardFactor) {
        require(detectorWindowFirstOffset in 0..LOOK_AHEAD_FRAMES) {
            "Detector window first offset must be within the look-ahead horizon."
        }
        require(detectorWindowLastOffset in detectorWindowFirstOffset..LOOK_AHEAD_FRAMES) {
            "Detector window last offset must be at or after the first offset and within look-ahead."
        }
        this.detectorWindowFirstOffset = detectorWindowFirstOffset
        this.detectorWindowLastOffset = detectorWindowLastOffset
    }

    /** May be changed from the control thread; applied at the next input-buffer boundary. */
    fun setEnabled(value: Boolean) {
        enabled = value
    }

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {
        supportsCurrentPcmFormat =
            inputAudioFormat.sampleRate == SAMPLE_RATE_HZ &&
                inputAudioFormat.channelCount == CHANNEL_COUNT &&
                inputAudioFormat.encoding == C.ENCODING_PCM_16BIT

        if (!supportsCurrentPcmFormat) {
            sampleRing = FloatArray(0)
            peakRing = FloatArray(0)
            truePeakMeter = null
            return AudioProcessor.AudioFormat.NOT_SET
        }

        // All scratch and ring storage is prepared off the realtime queueInput path.
        sampleRing = FloatArray(SAMPLE_RING_FRAMES * CHANNEL_COUNT)
        peakRing = FloatArray(PEAK_RING_FRAMES)
        truePeakMeter = OversampledTruePeakMeter(CHANNEL_COUNT)
        releaseCoefficient = exp(
            -1.0 / (releaseMs.toDouble() / 1_000.0 * SAMPLE_RATE_HZ)
        ).toFloat()
        resetStreamState(resetMetrics = true)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        if (!supportsCurrentPcmFormat || truePeakMeter == null) {
            val passthrough = replaceOutputBuffer(inputBuffer.remaining())
            passthrough.put(inputBuffer)
            passthrough.flip()
            return
        }

        val incomingBytes = inputBuffer.remaining()
        require(incomingBytes % BYTES_PER_FRAME == 0) {
            "PCM16 stereo input must contain complete frames."
        }

        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val incomingFrames = incomingBytes / BYTES_PER_FRAME

        if (!enabled) {
            // If OS ULTRA is switched off while look-ahead frames are queued,
            // release those original samples first, then pass the new buffer bit-exactly.
            val output = replaceOutputBuffer(
                bufferedSampleFrames * BYTES_PER_FRAME + incomingBytes
            ).order(ByteOrder.nativeOrder())
            drainPendingWithoutLimiting(output)
            output.put(input)
            output.flip()
            processedFrameCount += incomingFrames.toLong()
            hasProcessedAudio = true
            resetStreamState(resetMetrics = false)
            return
        }

        // A streaming limiter emits at most one frame per newly received frame.
        val output = replaceOutputBuffer(incomingFrames * BYTES_PER_FRAME)
            .order(ByteOrder.nativeOrder())

        repeat(incomingFrames) {
            val left = input.short
            val right = input.short
            queueFrame(left.toFloat() / 32768f, right.toFloat() / 32768f)

            if (bufferedSampleFrames > LOOK_AHEAD_FRAMES) {
                emitLimitedFrame(output)
            }
        }

        output.flip()
        hasProcessedAudio = true
    }

    override fun onQueueEndOfStream() {
        if (bufferedSampleFrames == 0) {
            resetStreamState(resetMetrics = false)
            return
        }

        // BaseAudioProcessor's output buffer may still contain frames emitted by
        // the most recent queueInput(). queueEndOfStream() does not invalidate
        // those frames, so preserve them before replaceOutputBuffer() reuses the
        // backing storage for the delayed tail.
        val pendingOutput = getOutput()
        val pendingOutputBytes = ByteArray(pendingOutput.remaining()).also {
            pendingOutput.get(it)
        }

        val pendingFrames = bufferedSampleFrames
        val output = replaceOutputBuffer(
            pendingOutputBytes.size + pendingFrames * BYTES_PER_FRAME
        ).order(ByteOrder.nativeOrder())
        output.put(pendingOutputBytes)

        if (!enabled) {
            drainPendingWithoutLimiting(output)
        } else {
            // Feed exactly ten future zero frames so every remaining real frame
            // gets the same detector window as a frame emitted during normal streaming.
            repeat(LOOK_AHEAD_FRAMES) {
                queueDetectorSilence()
                if (bufferedSampleFrames > 0 &&
                    framesSeen - framesEmitted > LOOK_AHEAD_FRAMES
                ) {
                    emitLimitedFrame(output)
                }
            }
        }

        // The padding belongs only to detector look-ahead, never to the output stream.
        output.flip()
        resetStreamState(resetMetrics = false)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        resetStreamState(resetMetrics = true)
        hasProcessedAudio = false
        processedFrameCount = 0L
    }

    override fun onReset() {
        supportsCurrentPcmFormat = false
        hasProcessedAudio = false
        processedFrameCount = 0L
        maximumGainReductionDb = 0f
        sampleRing = FloatArray(0)
        peakRing = FloatArray(0)
        truePeakMeter = null
        releaseCoefficient = 0f
        resetStreamState(resetMetrics = true)
    }

    private fun queueFrame(left: Float, right: Float) {
        val sampleOffset = sampleWriteSlot * CHANNEL_COUNT
        sampleRing[sampleOffset] = left
        sampleRing[sampleOffset + 1] = right
        sampleWriteSlot = (sampleWriteSlot + 1) % SAMPLE_RING_FRAMES
        bufferedSampleFrames++

        queueDetectorFrame(left, right)
    }

    private fun queueDetectorSilence() {
        queueDetectorFrame(0f, 0f)
    }

    private fun queueDetectorFrame(left: Float, right: Float) {
        peakRing[peakWriteSlot] = truePeakMeter?.processStereoFrame(left, right) ?: 0f
        peakWriteSlot = (peakWriteSlot + 1) % PEAK_RING_FRAMES
        framesSeen++
    }

    private fun emitLimitedFrame(output: ByteBuffer) {
        var localTruePeak = 0f
        val detectorWindowFrames = detectorWindowLastOffset - detectorWindowFirstOffset + 1
        val detectorWindowTrailingFrames = LOOK_AHEAD_FRAMES - detectorWindowLastOffset
        // The pending sample is the oldest frame in the look-ahead queue. Select
        // detector outputs for its configured [first, last] future-frame offsets.
        var peakSlot = peakWriteSlot - detectorWindowTrailingFrames - detectorWindowFrames
        while (peakSlot < 0) peakSlot += PEAK_RING_FRAMES
        repeat(detectorWindowFrames) {
            localTruePeak = maxOf(localTruePeak, peakRing[peakSlot])
            peakSlot++
            if (peakSlot == PEAK_RING_FRAMES) peakSlot = 0
        }

        // Keep a small reserve for detector quantization, linked gain movement and PCM16 output.
        // This is an experimental margin, not a universal reconstruction guarantee.
        val guardedCeiling = truePeakCeiling * truePeakGuardFactor
        val targetGain = if (localTruePeak > guardedCeiling && localTruePeak > 0f) {
            guardedCeiling / localTruePeak
        } else {
            1f
        }
        currentGain = if (targetGain < currentGain) {
            targetGain
        } else {
            minOf(targetGain, 1f - (1f - currentGain) * releaseCoefficient)
        }.coerceIn(0f, 1f)

        if (currentGain < minimumGain) {
            minimumGain = currentGain
            maximumGainReductionDb =
                (-20.0 * log10(minimumGain.toDouble())).toFloat()
        }

        val sampleOffset = sampleReadSlot * CHANNEL_COUNT
        output.putShort(toPcm16(sampleRing[sampleOffset] * currentGain))
        output.putShort(toPcm16(sampleRing[sampleOffset + 1] * currentGain))
        sampleReadSlot = (sampleReadSlot + 1) % SAMPLE_RING_FRAMES
        bufferedSampleFrames--
        framesEmitted++
        processedFrameCount++
    }

    private fun drainPendingWithoutLimiting(output: ByteBuffer) {
        while (bufferedSampleFrames > 0) {
            val sampleOffset = sampleReadSlot * CHANNEL_COUNT
            output.putShort(toPcm16(sampleRing[sampleOffset]))
            output.putShort(toPcm16(sampleRing[sampleOffset + 1]))
            sampleReadSlot = (sampleReadSlot + 1) % SAMPLE_RING_FRAMES
            bufferedSampleFrames--
            processedFrameCount++
        }
    }

    private fun toPcm16(sample: Float): Short = (sample * 32768f)
        .roundToInt()
        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        .toShort()

    private fun resetStreamState(resetMetrics: Boolean) {
        sampleRing.fill(0f)
        peakRing.fill(0f)
        truePeakMeter?.reset()
        sampleWriteSlot = 0
        sampleReadSlot = 0
        peakWriteSlot = 0
        bufferedSampleFrames = 0
        framesSeen = 0L
        framesEmitted = 0L
        currentGain = 1f
        minimumGain = 1f
        if (resetMetrics) {
            maximumGainReductionDb = 0f
        }
    }
}
