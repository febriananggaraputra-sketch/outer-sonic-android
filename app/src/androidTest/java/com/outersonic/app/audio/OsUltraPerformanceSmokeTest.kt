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
 * Threshold-free emulator/device smoke diagnostics for the OS ULTRA v1 PCM16 path.
 *
 * This is not an AndroidX Microbenchmark. Its timing is diagnostic only and must not be
 * reported as physical-device performance when the test runs on an emulator.
 */
@UnstableApi
class OsUltraPerformanceSmokeTest {

    @Test
    fun reportsBypassFortyFullAndCombinedEqOsUltraProcessingCost() {
        val bypass = measureScenario(
            name = "bypass",
            enabled = false,
            intensityPercent = 40f
        )
        val forty = measureScenario(
            name = "os-ultra-40",
            enabled = true,
            intensityPercent = 40f
        )
        val full = measureScenario(
            name = "os-ultra-100",
            enabled = true,
            intensityPercent = 100f
        )
        val combined = measureScenario(
            name = "eq-plus-os-ultra-40",
            enabled = true,
            intensityPercent = 40f,
            includeEqualizer = true
        )

        listOf(bypass, forty, full, combined).forEach { result ->
            assertTrue("${result.name} wall time must be measurable", result.medianWallTimeNs > 0L)
            Log.i(TAG, result.toLogString())
        }
    }

    private fun measureScenario(
        name: String,
        enabled: Boolean,
        intensityPercent: Float,
        includeEqualizer: Boolean = false
    ): ScenarioResult {
        val format = AudioProcessor.AudioFormat(
            SAMPLE_RATE_HZ,
            CHANNEL_COUNT,
            C.ENCODING_PCM_16BIT
        )
        val spatial = OsVirtualSurroundProcessor().apply {
            setEnabled(enabled)
            setIntensityPercent(intensityPercent)
            setOutputProfile(OsUltraOutputProfile.GENERAL_STEREO)
        }
        val spatialFormat = spatial.configure(format)
        assertEquals(SAMPLE_RATE_HZ, spatialFormat.sampleRate)
        assertEquals(CHANNEL_COUNT, spatialFormat.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, spatialFormat.encoding)
        spatial.flush()

        val equalizer = if (includeEqualizer) {
            TenBandEqualizerProcessor().apply {
                setAutoHeadroomEnabled(true)
                setPreampDb(-1.5f)
                setBandGainDb(1, 1.5f)
                setBandGainDb(4, -1f)
                setBandGainDb(7, 1f)
                val eqFormat = configure(format)
                assertEquals(SAMPLE_RATE_HZ, eqFormat.sampleRate)
                assertEquals(CHANNEL_COUNT, eqFormat.channelCount)
                assertEquals(C.ENCODING_PCM_16BIT, eqFormat.encoding)
                flush()
            }
        } else {
            null
        }

        val input = createInputBlock()
        var outputBytes = 0

        repeat(WARMUP_BLOCKS) {
            outputBytes = processBlock(input, equalizer, spatial)
        }
        assertEquals(BLOCK_BYTES, outputBytes)

        val cpuTimes = LongArray(MEASUREMENT_REPETITIONS) { -1L }
        val wallTimes = LongArray(MEASUREMENT_REPETITIONS)
        repeat(MEASUREMENT_REPETITIONS) { repetition ->
            val cpuStart = Debug.threadCpuTimeNanos()
            val wallStart = System.nanoTime()

            repeat(MEASURED_BLOCKS_PER_REPETITION) {
                outputBytes = processBlock(input, equalizer, spatial)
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
        assertEquals(expectedFrames, spatial.processedFrameCount)
        assertEquals(enabled, spatial.hasAppliedEffect)
        equalizer?.let { eq ->
            assertEquals(expectedFrames, eq.processedFrameCount)
        }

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
            processedFrames = spatial.processedFrameCount
        )
    }

    private fun processBlock(
        input: ByteBuffer,
        equalizer: TenBandEqualizerProcessor?,
        spatial: OsVirtualSurroundProcessor
    ): Int {
        input.position(0)
        if (equalizer != null) {
            equalizer.queueInput(input)
            val equalized = equalizer.output
            assertEquals(BLOCK_BYTES, equalized.remaining())
            spatial.queueInput(equalized)
        } else {
            spatial.queueInput(input)
        }
        return spatial.output.remaining()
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
            val wallRealtimeRatio = medianWallTimeNs.toDouble() / measuredAudioDurationNs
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
        const val TAG = "OuterSonicOsUltraSmoke"
        const val SAMPLE_RATE_HZ = 48_000
        const val CHANNEL_COUNT = 2
        const val FRAMES_PER_BLOCK = 480
        const val BLOCK_BYTES = FRAMES_PER_BLOCK * CHANNEL_COUNT * Short.SIZE_BYTES
        const val WARMUP_BLOCKS = 100
        const val MEASURED_BLOCKS_PER_REPETITION = 250
        const val MEASUREMENT_REPETITIONS = 3
    }
}
