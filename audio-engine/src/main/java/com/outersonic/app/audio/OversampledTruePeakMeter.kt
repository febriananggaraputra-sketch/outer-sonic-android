package com.outersonic.app.audio

import kotlin.math.abs
import kotlin.math.log10

/**
 * Four-phase, 12-tap oversampled peak estimator based on the FIR interpolator
 * described in Annex 2 of ITU-R BS.1770-5.
 *
 * This is a measurement utility only. It is not connected to the playback
 * limiter and does not alter audio samples.
 *
 * Input samples are interleaved Float PCM in nominal full-scale units. Values
 * outside [-1, 1] are accepted so measurements can report positive dBTP.
 */
class OversampledTruePeakMeter(
    private val channelCount: Int,
    val sampleRateHz: Int = SUPPORTED_SAMPLE_RATE_HZ
) {
    data class Reading(
        /** Maximum absolute input sample in this block, relative to full scale. */
        val samplePeak: Float,
        /** Maximum 4x FIR-interpolated absolute value in this block, relative to full scale. */
        val truePeak: Float
    ) {
        val samplePeakDbFs: Float
            get() = toDecibels(samplePeak)

        val truePeakDbTp: Float
            get() = toDecibels(truePeak)

        private fun toDecibels(value: Float): Float =
            if (value <= 0f || !value.isFinite()) {
                Float.NEGATIVE_INFINITY
            } else {
                (20.0 * log10(value.toDouble())).toFloat()
            }
    }

    companion object {
        const val SUPPORTED_SAMPLE_RATE_HZ = 48_000

        internal const val TAP_COUNT = 12
        private const val PHASE_COUNT = 4
        internal const val INTEGER_DELAY = 5

        // 4-phase, 12-tap FIR coefficients from the BS.1770-5 Annex 2 example.
        private val PHASE_COEFFICIENTS = arrayOf(
            floatArrayOf(
                0.001708984375f, 0.010986328125f, -0.0196533203125f,
                0.033203125f, -0.0594482421875f, 0.1373291015625f,
                0.97216796875f, -0.102294921875f, 0.047607421875f,
                -0.026611328125f, 0.014892578125f, -0.00830078125f
            ),
            floatArrayOf(
                -0.0291748046875f, 0.029296875f, -0.0517578125f,
                0.089111328125f, -0.16650390625f, 0.465087890625f,
                0.77978515625f, -0.2003173828125f, 0.1015625f,
                -0.0582275390625f, 0.0330810546875f, -0.0189208984375f
            ),
            floatArrayOf(
                -0.0189208984375f, 0.0330810546875f, -0.0582275390625f,
                0.1015625f, -0.2003173828125f, 0.77978515625f,
                0.465087890625f, -0.16650390625f, 0.089111328125f,
                -0.0517578125f, 0.029296875f, -0.0291748046875f
            ),
            floatArrayOf(
                -0.00830078125f, 0.014892578125f, -0.026611328125f,
                0.047607421875f, -0.102294921875f, 0.97216796875f,
                0.1373291015625f, -0.0594482421875f, 0.033203125f,
                -0.0196533203125f, 0.010986328125f, 0.001708984375f
            )
        )
    }

    private val history = Array(channelCount.coerceAtLeast(1)) { FloatArray(TAP_COUNT) }
    private var writeIndex = 0

    init {
        require(channelCount > 0) { "Channel count must be positive." }
        require(sampleRateHz == SUPPORTED_SAMPLE_RATE_HZ) {
            "The current Annex 2 FIR coefficient set supports 48 kHz input only."
        }
    }

    /**
     * Processes interleaved Float PCM without changing it.
     *
     * Filter history is retained across calls, so callers may pass arbitrary
     * frame-aligned chunks. The result reports peaks whose FIR output became
     * available while processing this block.
     */
    fun processInterleavedPcm(
        samples: FloatArray,
        offset: Int = 0,
        length: Int = samples.size - offset,
        frameTruePeakOutput: FloatArray? = null,
        frameTruePeakOffset: Int = 0
    ): Reading {
        require(offset >= 0 && offset <= samples.size) { "Offset is outside the input array." }
        require(length >= 0 && length <= samples.size - offset) {
            "Length is outside the input array."
        }
        require(length % channelCount == 0) {
            "Interleaved input length must contain a whole number of frames."
        }
        require(frameTruePeakOffset >= 0) { "Frame true-peak output offset must not be negative." }
        val frameCount = length / channelCount
        if (frameTruePeakOutput != null) {
            require(frameTruePeakOffset <= frameTruePeakOutput.size) {
                "Frame true-peak output offset is outside the output array."
            }
            require(frameCount <= frameTruePeakOutput.size - frameTruePeakOffset) {
                "Frame true-peak output does not have room for every input frame."
            }
        } else {
            require(frameTruePeakOffset == 0) {
                "A frame true-peak output offset requires an output array."
            }
        }
        if (length == 0) return Reading(0f, 0f)

        var blockSamplePeak = 0f
        var blockTruePeak = 0f
        val end = offset + length
        var inputIndex = offset
        var outputFrameIndex = frameTruePeakOffset

        while (inputIndex < end) {
            for (channel in 0 until channelCount) {
                val raw = samples[inputIndex + channel]
                val sample = if (raw.isFinite()) raw else 0f
                history[channel][writeIndex] = sample
                blockSamplePeak = maxOf(blockSamplePeak, abs(sample))
            }

            advanceWriteIndex()
            val frameTruePeak = currentFrameTruePeak()
            blockTruePeak = maxOf(blockTruePeak, frameTruePeak)
            frameTruePeakOutput?.set(outputFrameIndex, frameTruePeak)
            outputFrameIndex++
            inputIndex += channelCount
        }

        return Reading(blockSamplePeak, blockTruePeak)
    }

    /**
     * Processes one stereo frame without constructing a Reading object or
     * requiring caller-owned scratch/output arrays.
     *
     * The returned primitive peak matches the corresponding per-frame value
     * written by [processInterleavedPcm] when frameTruePeakOutput is supplied.
     */
    fun processStereoFrame(left: Float, right: Float): Float {
        require(channelCount == 2) {
            "Single-frame processing requires a stereo meter."
        }

        history[0][writeIndex] = if (left.isFinite()) left else 0f
        history[1][writeIndex] = if (right.isFinite()) right else 0f
        advanceWriteIndex()
        return currentFrameTruePeak()
    }

    private fun advanceWriteIndex() {
        writeIndex++
        if (writeIndex == TAP_COUNT) writeIndex = 0
    }

    private fun currentFrameTruePeak(): Float {
        var frameTruePeak = 0f
        for (channel in 0 until channelCount) {
            val channelHistory = history[channel]
            val delayedSample = channelHistory[(writeIndex + INTEGER_DELAY) % TAP_COUNT]
            frameTruePeak = maxOf(frameTruePeak, abs(delayedSample))

            for (phase in 0 until PHASE_COUNT) {
                val coefficients = PHASE_COEFFICIENTS[phase]
                var interpolated = 0f
                for (tap in 0 until TAP_COUNT) {
                    interpolated += channelHistory[(writeIndex + tap) % TAP_COUNT] *
                        coefficients[tap]
                }
                frameTruePeak = maxOf(frameTruePeak, abs(interpolated))
            }
        }
        return frameTruePeak
    }

    /**
     * Flushes the FIR tail at end-of-stream, then resets history for the next
     * measurement. Call once after the final input block to include delayed
     * interpolated peaks near the end of the signal.
     */
    fun finish(): Reading {
        var tailTruePeak = 0f
        repeat(TAP_COUNT) {
            for (channel in 0 until channelCount) {
                history[channel][writeIndex] = 0f
            }
            writeIndex++
            if (writeIndex == TAP_COUNT) writeIndex = 0

            for (channel in 0 until channelCount) {
                val channelHistory = history[channel]
                val delayedSample = channelHistory[(writeIndex + INTEGER_DELAY) % TAP_COUNT]
                tailTruePeak = maxOf(tailTruePeak, abs(delayedSample))

                for (phase in 0 until PHASE_COUNT) {
                    val coefficients = PHASE_COEFFICIENTS[phase]
                    var interpolated = 0f
                    for (tap in 0 until TAP_COUNT) {
                        interpolated += channelHistory[(writeIndex + tap) % TAP_COUNT] *
                            coefficients[tap]
                    }
                    tailTruePeak = maxOf(tailTruePeak, abs(interpolated))
                }
            }
        }

        reset()
        return Reading(0f, tailTruePeak)
    }

    /** Clears interpolation history and starts a fresh measurement. */
    fun reset() {
        history.forEach { it.fill(0f) }
        writeIndex = 0
    }
}
