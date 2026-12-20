package com.outersonic.audio.engine.benchmark

import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.outersonic.app.audio.ParametricEqBand
import com.outersonic.app.audio.ParametricFilterType
import com.outersonic.app.audio.TenBandEqualizerProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Physical-device microbenchmarks for the reusable PCM DSP engine.
 *
 * Run with :audio-engine-benchmark:connectedCheck on a physical Android device.
 * Do not suppress benchmark configuration errors or run this suite on an emulator.
 */
@UnstableApi
class AudioEngineMicrobenchmark {

    @get:Rule
    val benchmarkRule = BenchmarkRule()

    @Test
    fun flatPcm16StereoProcessing() {
        runScenario(fullChain = false)
    }

    @Test
    fun fullEqToneAndFiveBandPeqPcm16StereoProcessing() {
        runScenario(fullChain = true)
    }

    private fun runScenario(fullChain: Boolean) {
        val processor = createProcessor(fullChain)
        val input = createInputBlock()
        var outputBytes = 0

        benchmarkRule.measureRepeated {
            runWithMeasurementDisabled {
                input.position(0)
            }
            processor.queueInput(input)
            outputBytes = processor.getOutput().remaining()
        }

        assertEquals(BLOCK_BYTES, outputBytes)
        assertTrue("The processor must consume frames during the benchmark", processor.processedFrameCount > 0L)
    }

    private fun createProcessor(fullChain: Boolean): TenBandEqualizerProcessor {
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)

        if (fullChain) {
            for (band in 0 until TenBandEqualizerProcessor.BAND_COUNT) {
                processor.setBandGainDb(band, if (band % 2 == 0) 3f else -2f)
            }
            processor.setBassDb(3f)
            processor.setTrebleDb(2f)
            processor.setVocalDb(1.5f)
            processor.setPreampDb(-3f)

            val frequencies = floatArrayOf(80f, 250f, 1_000f, 4_000f, 12_000f)
            for (band in 0 until TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT) {
                processor.setParametricFilter(
                    band,
                    ParametricEqBand(
                        enabled = true,
                        type = ParametricFilterType.PEAK,
                        frequencyHz = frequencies[band],
                        q = 0.9f,
                        gainDb = if (band % 2 == 0) 2f else -1.5f
                    )
                )
            }
        }

        val configured = processor.configure(
            AudioProcessor.AudioFormat(
                SAMPLE_RATE_HZ,
                CHANNEL_COUNT,
                C.ENCODING_PCM_16BIT
            )
        )
        assertEquals(SAMPLE_RATE_HZ, configured.sampleRate)
        assertEquals(CHANNEL_COUNT, configured.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configured.encoding)
        processor.flush()
        return processor
    }

    private fun createInputBlock(): ByteBuffer {
        val input = ByteBuffer.allocateDirect(BLOCK_BYTES).order(ByteOrder.nativeOrder())
        repeat(FRAMES_PER_BLOCK) { frame ->
            val timeSeconds = frame.toDouble() / SAMPLE_RATE_HZ
            val left = (
                6_000.0 * sin(2.0 * PI * 110.0 * timeSeconds) +
                    2_500.0 * sin(2.0 * PI * 1_000.0 * timeSeconds) +
                    1_500.0 * sin(2.0 * PI * 6_000.0 * timeSeconds)
                ).toInt()
            val right = (
                5_500.0 * sin(2.0 * PI * 130.0 * timeSeconds + 0.2) +
                    2_000.0 * sin(2.0 * PI * 1_200.0 * timeSeconds + 0.4) +
                    1_200.0 * sin(2.0 * PI * 7_000.0 * timeSeconds + 0.1)
                ).toInt()
            input.putShort(left.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            input.putShort(right.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        }
        input.flip()
        return input
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val CHANNEL_COUNT = 2
        const val FRAMES_PER_BLOCK = 480
        const val BLOCK_BYTES = FRAMES_PER_BLOCK * CHANNEL_COUNT * Short.SIZE_BYTES
    }
}
