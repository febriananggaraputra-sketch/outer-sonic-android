package com.outersonic.app.audio

import android.os.Debug
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reports a repeatable PCM processing smoke measurement on the current device.
 *
 * This is deliberately not a statistically controlled AndroidX Microbenchmark.
 * It has no timing threshold and must not be used to claim physical-device
 * performance from an emulator run.
 */
@UnstableApi
class AudioEnginePerformanceSmokeTest {

    @Test
    fun reportsFlatAndFullPcm16StereoProcessingCost() {
        val flat = measureScenario("flat") { }
        val full = measureScenario("full") { processor ->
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

        assertTrue("Flat-chain wall time must be measurable", flat.medianWallTimeNs > 0L)
        assertTrue("Full-chain wall time must be measurable", full.medianWallTimeNs > 0L)
        Log.i(TAG, "flat: ${flat.toLogString()}")
        Log.i(TAG, "full: ${full.toLogString()}")
    }

    private fun measureScenario(
        name: String,
        configureProcessor: (TenBandEqualizerProcessor) -> Unit
    ): ScenarioResult {
        val processor = TenBandEqualizerProcessor()
        processor.setAutoHeadroomEnabled(false)
        configureProcessor(processor)

        val format = AudioProcessor.AudioFormat(
            SAMPLE_RATE_HZ,
            CHANNEL_COUNT,
            C.ENCODING_PCM_16BIT
        )
        val configured = processor.configure(format)
        assertEquals(SAMPLE_RATE_HZ, configured.sampleRate)
        assertEquals(CHANNEL_COUNT, configured.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configured.encoding)
        processor.flush()

        val input = createInputBlock()
        var outputBytes = 0

        repeat(WARMUP_BLOCKS) {
            outputBytes = processBlock(processor, input)
        }
        assertEquals(BLOCK_BYTES, outputBytes)

        val cpuTimes = LongArray(MEASUREMENT_REPETITIONS) { -1L }
        val wallTimes = LongArray(MEASUREMENT_REPETITIONS)
        repeat(MEASUREMENT_REPETITIONS) { repetition ->
            val cpuStart = Debug.threadCpuTimeNanos()
            val wallStart = System.nanoTime()

            repeat(MEASURED_BLOCKS_PER_REPETITION) {
                outputBytes = processBlock(processor, input)
            }

            wallTimes[repetition] = System.nanoTime() - wallStart
            val cpuEnd = Debug.threadCpuTimeNanos()
            if (cpuStart >= 0L && cpuEnd >= cpuStart) {
                cpuTimes[repetition] = cpuEnd - cpuStart
            }
        }

        assertEquals(BLOCK_BYTES, outputBytes)
        val expectedFrames = (
            WARMUP_BLOCKS +
                MEASUREMENT_REPETITIONS * MEASURED_BLOCKS_PER_REPETITION
            ).toLong() * FRAMES_PER_BLOCK
        assertEquals(expectedFrames, processor.processedFrameCount)

        wallTimes.sort()
        val medianWall = wallTimes[wallTimes.size / 2]
        val validCpuTimes = cpuTimes.filter { it >= 0L }.sorted()
        val medianCpu = validCpuTimes.getOrNull(validCpuTimes.size / 2) ?: -1L
        return ScenarioResult(
            name = name,
            measuredAudioDurationNs = MEASURED_BLOCKS_PER_REPETITION.toLong() *
                FRAMES_PER_BLOCK * MEASUREMENT_REPETITIONS * 1_000_000_000L /
                SAMPLE_RATE_HZ,
            medianWallTimeNs = medianWall,
            medianThreadCpuTimeNs = medianCpu,
            processedFrames = processor.processedFrameCount
        )
    }

    private fun processBlock(
        processor: TenBandEqualizerProcessor,
        input: ByteBuffer
    ): Int {
        input.position(0)
        processor.queueInput(input)
        return processor.getOutput().remaining()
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

    private data class ScenarioResult(
        val name: String,
        val measuredAudioDurationNs: Long,
        val medianWallTimeNs: Long,
        val medianThreadCpuTimeNs: Long,
        val processedFrames: Long
    ) {
        fun toLogString(): String {
            val wallRealtimeRatio =
                medianWallTimeNs.toDouble() / measuredAudioDurationNs
            val cpuRealtimeRatio = if (medianThreadCpuTimeNs >= 0L) {
                "%.4f".format(medianThreadCpuTimeNs.toDouble() / measuredAudioDurationNs)
            } else {
                "unavailable"
            }
            return "scenario=$name, frames=$processedFrames, " +
                "audioMs=${measuredAudioDurationNs / 1_000_000.0}, " +
                "medianWallMs=${medianWallTimeNs / 1_000_000.0}, " +
                "medianWallRealtimeRatio=${"%.4f".format(wallRealtimeRatio)}, " +
                "medianThreadCpuMs=${
                    if (medianThreadCpuTimeNs >= 0L) medianThreadCpuTimeNs / 1_000_000.0
                    else "unavailable"
                }, medianThreadCpuRealtimeRatio=$cpuRealtimeRatio"
        }
    }

    private companion object {
        const val TAG = "OuterSonicDspSmoke"
        const val SAMPLE_RATE_HZ = 48_000
        const val CHANNEL_COUNT = 2
        const val FRAMES_PER_BLOCK = 480 // 10 ms at 48 kHz.
        const val BLOCK_BYTES = FRAMES_PER_BLOCK * CHANNEL_COUNT * Short.SIZE_BYTES
        const val WARMUP_BLOCKS = 100
        const val MEASURED_BLOCKS_PER_REPETITION = 250
        const val MEASUREMENT_REPETITIONS = 3
    }
}
