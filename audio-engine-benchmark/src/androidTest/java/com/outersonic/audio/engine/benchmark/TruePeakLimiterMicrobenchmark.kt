package com.outersonic.audio.engine.benchmark

import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.outersonic.app.audio.TruePeakLimiterAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Physical-device microbenchmarks for the experimental streaming true-peak limiter.
 *
 * Run with :audio-engine-benchmark:connectedCheck on a physical Android device.
 * These timings are not production guarantees and must not be inferred from emulator runs.
 */
@UnstableApi
class TruePeakLimiterMicrobenchmark {

    @get:Rule
    val benchmarkRule = BenchmarkRule()

    @Test
    fun streamingTruePeakLimiterBypassPcm16StereoProcessing() {
        runScenario(enabled = false)
    }

    @Test
    fun streamingTruePeakLimiterActivePcm16StereoProcessing() {
        runScenario(enabled = true)
    }

    private fun runScenario(enabled: Boolean) {
        val processor = createProcessor(enabled)
        val input = createInputBlock()

        if (enabled) {
            // Prime the ten-frame look-ahead outside the measured interval.
            // The priming samples match the start of the periodic benchmark fixture.
            processor.queueInput(createPrimingBlock())
            assertEquals(0, processor.getOutput().remaining())
        }

        var outputBytes = 0
        benchmarkRule.measureRepeated {
            runWithMeasurementDisabled {
                input.position(0)
            }
            processor.queueInput(input)
            outputBytes = processor.getOutput().remaining()
        }

        assertEquals(BLOCK_BYTES, outputBytes)
        assertTrue("The processor must process audio during the benchmark", processor.hasProcessedAudio)
        assertTrue("The processor must emit frames during steady-state processing",
            processor.processedFrameCount > 0L)

        if (enabled) {
            assertTrue(
                "The active limiter fixture must exercise gain reduction",
                processor.maximumGainReductionDb > 0f
            )

            // Finish and drain the eight real look-ahead frames outside measurement.
            processor.queueEndOfStream()
            assertEquals(
                TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES * BYTES_PER_FRAME,
                processor.getOutput().remaining()
            )
            assertTrue("Active limiter must finish after draining its tail", processor.isEnded)
        } else {
            processor.queueEndOfStream()
            assertEquals(0, processor.getOutput().remaining())
            assertTrue("Bypass stream must end without delayed output", processor.isEnded)
        }
    }

    private fun createProcessor(enabled: Boolean): TruePeakLimiterAudioProcessor {
        val processor = TruePeakLimiterAudioProcessor(initiallyEnabled = enabled)
        val configured = processor.configure(
            AudioProcessor.AudioFormat(SAMPLE_RATE_HZ, CHANNEL_COUNT, C.ENCODING_PCM_16BIT)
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
            // Continue immediately after the look-ahead priming frames so the
            // detector sees one contiguous periodic stream at measurement start.
            putFrame(
                input,
                frame + TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES
            )
        }
        input.flip()
        return input
    }

    private fun createPrimingBlock(): ByteBuffer {
        val input = ByteBuffer.allocateDirect(
            TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES * BYTES_PER_FRAME
        ).order(ByteOrder.nativeOrder())
        repeat(TruePeakLimiterAudioProcessor.LOOK_AHEAD_FRAMES) { frame -> putFrame(input, frame) }
        input.flip()
        return input
    }

    private fun putFrame(buffer: ByteBuffer, frame: Int) {
        val timeSeconds = frame.toDouble() / SAMPLE_RATE_HZ
        val left = (
            20_000.0 * sin(2.0 * PI * 1_000.0 * timeSeconds) +
                11_000.0 * sin(2.0 * PI * 5_000.0 * timeSeconds + 0.3) +
                9_000.0 * sin(2.0 * PI * 11_000.0 * timeSeconds + 0.8)
            )
        val right = (
            19_000.0 * sin(2.0 * PI * 1_000.0 * timeSeconds + 0.2) +
                10_500.0 * sin(2.0 * PI * 5_000.0 * timeSeconds + 0.9) +
                9_000.0 * sin(2.0 * PI * 11_000.0 * timeSeconds + 1.1)
            )
        buffer.putShort(toPcm16(left))
        buffer.putShort(toPcm16(right))
    }

    private fun toPcm16(value: Double): Short =
        value.roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()

    private companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val CHANNEL_COUNT = 2
        const val FRAMES_PER_BLOCK = 480
        const val BYTES_PER_FRAME = CHANNEL_COUNT * Short.SIZE_BYTES
        const val BLOCK_BYTES = FRAMES_PER_BLOCK * BYTES_PER_FRAME
    }
}
