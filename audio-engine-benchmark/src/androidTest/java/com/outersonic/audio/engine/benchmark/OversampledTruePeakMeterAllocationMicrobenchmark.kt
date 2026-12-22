package com.outersonic.audio.engine.benchmark

import androidx.benchmark.BlackHole
import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import com.outersonic.app.audio.OversampledTruePeakMeter
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Rule
import org.junit.Test

/**
 * Physical-device comparison of the previous one-frame block API and the
 * scalar stereo-frame API used by the experimental limiter detector.
 *
 * AndroidX Microbenchmark reports timing and allocation counts. Run this on a
 * physical Android device; assembly in CI does not execute the measurements.
 */
class OversampledTruePeakMeterAllocationMicrobenchmark {

    @get:Rule
    val benchmarkRule = BenchmarkRule()

    @Test
    fun legacySingleFrameBlockPath() {
        val meter = OversampledTruePeakMeter(channelCount = CHANNEL_COUNT)
        val fixture = createFixture()
        val frameSamples = FloatArray(CHANNEL_COUNT)
        val framePeak = FloatArray(1)

        benchmarkRule.measureRepeated {
            var blockPeak = 0f
            for (frame in 0 until FRAMES_PER_BLOCK) {
                frameSamples[0] = fixture[frame * CHANNEL_COUNT]
                frameSamples[1] = fixture[frame * CHANNEL_COUNT + 1]
                // This models the former detector call: reusable one-frame
                // scratch/output arrays, but a Reading result per API call.
                meter.processInterleavedPcm(
                    samples = frameSamples,
                    frameTruePeakOutput = framePeak
                )
                blockPeak = maxOf(blockPeak, framePeak[0])
            }
            BlackHole.consume(blockPeak)
        }
    }

    @Test
    fun scalarStereoFramePath() {
        val meter = OversampledTruePeakMeter(channelCount = CHANNEL_COUNT)
        val fixture = createFixture()

        benchmarkRule.measureRepeated {
            var blockPeak = 0f
            for (frame in 0 until FRAMES_PER_BLOCK) {
                val sampleOffset = frame * CHANNEL_COUNT
                blockPeak = maxOf(
                    blockPeak,
                    meter.processStereoFrame(
                        left = fixture[sampleOffset],
                        right = fixture[sampleOffset + 1]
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

    private companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val CHANNEL_COUNT = 2
        const val FRAMES_PER_BLOCK = 480
    }
}
