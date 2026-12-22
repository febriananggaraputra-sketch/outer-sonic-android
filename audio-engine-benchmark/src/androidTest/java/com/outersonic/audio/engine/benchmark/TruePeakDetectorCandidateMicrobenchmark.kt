package com.outersonic.audio.engine.benchmark

import androidx.benchmark.BlackHole
import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import com.outersonic.app.audio.OversampledTruePeakMeter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Rule
import org.junit.Test

/**
 * Physical-device cost comparison for the current 4x Annex 2 meter and the
 * test-only 8x/16x, 32-tap Blackman-windowed-sinc research candidates.
 *
 * This benchmark measures computation only. It does not qualify either
 * candidate as a standardized/certified true-peak reference or change
 * production DSP.
 */
class TruePeakDetectorCandidateMicrobenchmark {

    @get:Rule
    val benchmarkRule = BenchmarkRule()

    @Test
    fun annex2FourTimesStereoMeter() {
        val meter = OversampledTruePeakMeter(channelCount = CHANNEL_COUNT)
        val fixture = createFixture()

        benchmarkRule.measureRepeated {
            var blockPeak = 0f
            for (frame in 0 until FRAMES_PER_BLOCK) {
                val offset = frame * CHANNEL_COUNT
                blockPeak = maxOf(
                    blockPeak,
                    meter.processStereoFrame(
                        left = fixture[offset],
                        right = fixture[offset + 1]
                    )
                )
            }
            BlackHole.consume(blockPeak)
        }
    }

    @Test
    fun eightTimesWindowedSinc32TapResearchCandidate() {
        runCandidateBenchmark(oversamplingFactor = 8)
    }

    @Test
    fun sixteenTimesWindowedSinc32TapResearchCandidate() {
        runCandidateBenchmark(oversamplingFactor = 16)
    }

    private fun runCandidateBenchmark(oversamplingFactor: Int) {
        // Coefficients, history and input fixture are prepared outside measurement.
        val candidate = WindowedSincPeakCandidate(oversamplingFactor)
        val fixture = createFixture()

        benchmarkRule.measureRepeated {
            var blockPeak = 0f
            for (frame in 0 until FRAMES_PER_BLOCK) {
                val offset = frame * CHANNEL_COUNT
                blockPeak = maxOf(
                    blockPeak,
                    candidate.processStereoFrame(
                        left = fixture[offset],
                        right = fixture[offset + 1]
                    )
                )
            }
            BlackHole.consume(blockPeak)
        }
    }

    private fun createFixture(): FloatArray {
        val samples = FloatArray(FRAMES_PER_BLOCK * CHANNEL_COUNT)
        repeat(FRAMES_PER_BLOCK) { frame ->
            val timeSeconds = frame.toDouble() / SAMPLE_RATE_HZ
            val left = (
                0.40 * sin(2.0 * PI * 1_000.0 * timeSeconds) +
                    0.24 * sin(2.0 * PI * 5_000.0 * timeSeconds + 0.3) +
                    0.15 * sin(2.0 * PI * 11_000.0 * timeSeconds + 0.7)
                ).toFloat()
            val right = (
                0.38 * sin(2.0 * PI * 1_000.0 * timeSeconds + 0.2) +
                    0.22 * sin(2.0 * PI * 5_000.0 * timeSeconds + 0.9) +
                    0.15 * sin(2.0 * PI * 11_000.0 * timeSeconds + 1.1)
                ).toFloat()
            samples[frame * CHANNEL_COUNT] = left
            samples[frame * CHANNEL_COUNT + 1] = right
        }
        return samples
    }

    /**
     * Benchmark-local implementation of the same candidate coefficient family
     * used by OversampledTruePeakAccuracySweepTest. The history is causal and
     * fixed-size; no per-frame buffers or coefficient objects are allocated.
     */
    private class WindowedSincPeakCandidate(
        private val phaseCount: Int,
        private val tapCount: Int = CANDIDATE_TAP_COUNT
    ) {
        private val filters = createBlackmanWindowedSincFilters(phaseCount, tapCount)
        private val history = Array(CHANNEL_COUNT) { DoubleArray(tapCount) }
        private val integerDelay = tapCount / 2
        private var writeIndex = 0

        init {
            require(phaseCount > 0)
            require(tapCount >= 4 && tapCount % 2 == 0)
        }

        fun processStereoFrame(left: Float, right: Float): Float {
            history[0][writeIndex] = if (left.isFinite()) left.toDouble() else 0.0
            history[1][writeIndex] = if (right.isFinite()) right.toDouble() else 0.0

            var framePeak = 0.0
            for (channel in 0 until CHANNEL_COUNT) {
                val channelHistory = history[channel]
                val delayedIndex = (writeIndex - integerDelay + tapCount) % tapCount
                framePeak = maxOf(framePeak, abs(channelHistory[delayedIndex]))

                for (coefficients in filters) {
                    var interpolated = 0.0
                    for (tap in 0 until tapCount) {
                        // tap 0 is the oldest sample; tapCount - 1 is current.
                        val sampleIndex = (writeIndex + 1 + tap) % tapCount
                        interpolated += channelHistory[sampleIndex] * coefficients[tap]
                    }
                    framePeak = maxOf(framePeak, abs(interpolated))
                }
            }

            writeIndex++
            if (writeIndex == tapCount) writeIndex = 0
            return framePeak.toFloat()
        }

        private fun createBlackmanWindowedSincFilters(
            phases: Int,
            taps: Int
        ): Array<DoubleArray> = Array(phases) { phaseIndex ->
            val center = (taps - 1) / 2.0 + (phaseIndex + 0.5) / phases - 0.5
            val coefficients = DoubleArray(taps) { tap ->
                val distance = tap - center
                val sinc = if (abs(distance) < 1.0e-12) {
                    1.0
                } else {
                    sin(PI * distance) / (PI * distance)
                }
                val windowPosition = tap.toDouble() / (taps - 1)
                val window = 0.42 -
                    0.5 * cos(2.0 * PI * windowPosition) +
                    0.08 * cos(4.0 * PI * windowPosition)
                sinc * window
            }
            val normalization = coefficients.sum()
            for (tap in coefficients.indices) {
                coefficients[tap] /= normalization
            }
            coefficients
        }
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val CHANNEL_COUNT = 2
        const val FRAMES_PER_BLOCK = 480
        const val CANDIDATE_TAP_COUNT = 32
    }
}
