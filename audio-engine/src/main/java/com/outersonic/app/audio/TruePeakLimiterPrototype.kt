package com.outersonic.app.audio

import kotlin.math.exp
import kotlin.math.log10

/**
 * Experimental block-based linked-stereo true-peak limiter prototype.
 *
 * It uses the current 48 kHz, 4-phase / 12-tap meter to derive a look-ahead
 * gain envelope, then applies the same gain to left and right. It is deliberately
 * not wired into the playback graph: real-time buffering, chunk continuity,
 * PCM16 rounding, latency and physical-device cost must be validated separately.
 */
class TruePeakLimiterPrototype(
    val truePeakCeiling: Float = DEFAULT_TRUE_PEAK_CEILING,
    val releaseMs: Float = DEFAULT_RELEASE_MS
) {
    data class Result(
        /** Limited interleaved stereo Float PCM; same frame count as the input slice. */
        val outputSamples: FloatArray,
        val inputSamplePeak: Float,
        val inputTruePeak: Float,
        val outputSamplePeak: Float,
        val outputTruePeak: Float,
        /** Maximum attenuation in dB; zero means no gain reduction. */
        val maximumGainReductionDb: Float,
        /** Input frames that a future streaming integration must buffer before output. */
        val lookAheadFrames: Int
    )

    companion object {
        const val CHANNEL_COUNT = 2
        const val SAMPLE_RATE_HZ = OversampledTruePeakMeter.SUPPORTED_SAMPLE_RATE_HZ
        const val DEFAULT_TRUE_PEAK_CEILING = 0.92f
        const val DEFAULT_RELEASE_MS = 100f

        // The meter FIR result is available after its group delay. The detector
        // scans a short window around that center so a peak between two samples
        // reduces both adjacent output samples with one linked gain envelope.
        private const val DETECTOR_WINDOW_BACK_FRAMES = 2
        private const val DETECTOR_WINDOW_FORWARD_FRAMES = 3
        private const val FIR_TAIL_FRAMES = OversampledTruePeakMeter.TAP_COUNT
    }

    val requiredLookAheadFrames: Int =
        OversampledTruePeakMeter.INTEGER_DELAY + DETECTOR_WINDOW_FORWARD_FRAMES

    private val releaseCoefficient = exp(
        -1.0 / (releaseMs.toDouble() / 1_000.0 * SAMPLE_RATE_HZ)
    ).toFloat()

    init {
        require(truePeakCeiling.isFinite() && truePeakCeiling > 0f && truePeakCeiling < 1f) {
            "True-peak ceiling must be finite and strictly between zero and full scale."
        }
        require(releaseMs.isFinite() && releaseMs > 0f) {
            "Release time must be finite and greater than zero."
        }
    }

    /**
     * Limits one complete interleaved stereo block.
     *
     * The input is not modified. Non-finite samples are sanitized to silence,
     * matching the measurement utility. The returned Float samples have not
     * been quantized back to PCM16.
     */
    fun processInterleavedPcm(
        samples: FloatArray,
        offset: Int = 0,
        length: Int = samples.size - offset
    ): Result {
        require(offset >= 0 && offset <= samples.size) {
            "Offset is outside the input array."
        }
        require(length >= 0 && length <= samples.size - offset) {
            "Length is outside the input array."
        }
        require(length % CHANNEL_COUNT == 0) {
            "Interleaved stereo input must contain whole frames."
        }

        val frameCount = length / CHANNEL_COUNT
        if (frameCount == 0) {
            return Result(
                outputSamples = FloatArray(0),
                inputSamplePeak = 0f,
                inputTruePeak = 0f,
                outputSamplePeak = 0f,
                outputTruePeak = 0f,
                maximumGainReductionDb = 0f,
                lookAheadFrames = requiredLookAheadFrames
            )
        }

        val input = FloatArray(length) { index ->
            val value = samples[offset + index]
            if (value.isFinite()) value else 0f
        }
        val paddedFrameCount = frameCount + FIR_TAIL_FRAMES
        val paddedInput = FloatArray(paddedFrameCount * CHANNEL_COUNT)
        input.copyInto(paddedInput, endIndex = input.size)

        val detectorFramePeaks = FloatArray(paddedFrameCount)
        val inputMeter = OversampledTruePeakMeter(CHANNEL_COUNT)
        val inputReading = inputMeter.processInterleavedPcm(
            samples = paddedInput,
            frameTruePeakOutput = detectorFramePeaks
        )
        val inputTail = inputMeter.finish()
        val inputTruePeak = maxOf(inputReading.truePeak, inputTail.truePeak)

        val output = FloatArray(length)
        var currentGain = 1f
        var minimumGain = 1f
        val detectorCenterDelay = OversampledTruePeakMeter.INTEGER_DELAY

        repeat(frameCount) { frame ->
            val detectorStart = maxOf(
                0,
                frame + detectorCenterDelay - DETECTOR_WINDOW_BACK_FRAMES
            )
            val detectorEnd = minOf(
                detectorFramePeaks.lastIndex,
                frame + detectorCenterDelay + DETECTOR_WINDOW_FORWARD_FRAMES
            )
            var localTruePeak = 0f
            for (detectorFrame in detectorStart..detectorEnd) {
                localTruePeak = maxOf(localTruePeak, detectorFramePeaks[detectorFrame])
            }

            val targetGain = if (localTruePeak > truePeakCeiling && localTruePeak > 0f) {
                truePeakCeiling / localTruePeak
            } else {
                1f
            }

            currentGain = if (targetGain < currentGain) {
                // Look-ahead permits an immediate attack before the measured peak.
                targetGain
            } else {
                // Exponential release avoids a hard gain step when the peak clears.
                minOf(
                    targetGain,
                    1f - (1f - currentGain) * releaseCoefficient
                )
            }.coerceIn(0f, 1f)
            minimumGain = minOf(minimumGain, currentGain)

            val sampleIndex = frame * CHANNEL_COUNT
            output[sampleIndex] = input[sampleIndex] * currentGain
            output[sampleIndex + 1] = input[sampleIndex + 1] * currentGain
        }

        val paddedOutput = FloatArray(paddedFrameCount * CHANNEL_COUNT)
        output.copyInto(paddedOutput, endIndex = output.size)
        val outputMeter = OversampledTruePeakMeter(CHANNEL_COUNT)
        val outputReading = outputMeter.processInterleavedPcm(paddedOutput)
        val outputTail = outputMeter.finish()
        val maximumOutputTruePeak = maxOf(outputReading.truePeak, outputTail.truePeak)

        val gainReductionDb = if (minimumGain < 1f) {
            (-20.0 * log10(minimumGain.toDouble())).toFloat()
        } else {
            0f
        }

        return Result(
            outputSamples = output,
            inputSamplePeak = inputReading.samplePeak,
            inputTruePeak = inputTruePeak,
            outputSamplePeak = outputReading.samplePeak,
            outputTruePeak = maximumOutputTruePeak,
            maximumGainReductionDb = gainReductionDb,
            lookAheadFrames = requiredLookAheadFrames
        )
    }
}
