package com.outersonic.audio.engine.benchmark

import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.outersonic.app.audio.OsVirtualSurroundProcessor
import com.outersonic.app.audio.OsUltraOutputProfile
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
 * Physical-device microbenchmarks for OS ULTRA v1.
 *
 * Run with :audio-engine-benchmark:connectedCheck on a physical Android device.
 * Do not interpret emulator timings as device performance or acoustic evidence.
 */
@UnstableApi
class OsVirtualSurroundMicrobenchmark {

    @get:Rule
    val benchmarkRule = BenchmarkRule()

    @Test
    fun osUltraBypassPcm16StereoProcessing() {
        runSpatialScenario(enabled = false, intensityPercent = 40f)
    }

    @Test
    fun osUltraFortyPercentPcm16StereoProcessing() {
        runSpatialScenario(enabled = true, intensityPercent = 40f)
    }

    @Test
    fun osUltraFullIntensityPcm16StereoProcessing() {
        runSpatialScenario(enabled = true, intensityPercent = 100f)
    }

    @Test
    fun osUltraHeadphonesTwsOutputProfileAtFortyPercent() {
        runSpatialScenario(true, 40f, OsUltraOutputProfile.HEADPHONES_TWS)
    }

    @Test
    fun osUltraStereoSpeakersOutputProfileAtFortyPercent() {
        runSpatialScenario(true, 40f, OsUltraOutputProfile.STEREO_SPEAKERS)
    }

    @Test
    fun equalizerAndOsUltraFortyPercentCombinedProcessing() {
        val equalizer = TenBandEqualizerProcessor().apply {
            setAutoHeadroomEnabled(true)
            setPreampDb(-1.5f)
            setBandGainDb(1, 1.5f)
            setBandGainDb(4, -1f)
            setBandGainDb(7, 1f)
            configureAudioProcessor()
        }
        val spatial = configuredSpatialProcessor(enabled = true, intensityPercent = 40f)
        val input = createInputBlock()
        var outputBytes = 0

        benchmarkRule.measureRepeated {
            runWithMeasurementDisabled {
                input.position(0)
            }
            equalizer.queueInput(input)
            spatial.queueInput(equalizer.getOutput())
            outputBytes = spatial.getOutput().remaining()
        }

        assertEquals(BLOCK_BYTES, outputBytes)
        assertTrue("The EQ stage must consume frames", equalizer.processedFrameCount > 0L)
        assertTrue("The OS ULTRA stage must consume frames", spatial.processedFrameCount > 0L)
        assertTrue("The OS ULTRA stage must report an applied effect", spatial.hasAppliedEffect)
    }

    private fun runSpatialScenario(
        enabled: Boolean,
        intensityPercent: Float,
        outputProfile: OsUltraOutputProfile = OsUltraOutputProfile.GENERAL_STEREO
    ) {
        val processor = configuredSpatialProcessor(enabled, intensityPercent, outputProfile)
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
        assertTrue("The processor must consume frames", processor.processedFrameCount > 0L)
        assertEquals(enabled, processor.hasAppliedEffect)
    }

    private fun configuredSpatialProcessor(
        enabled: Boolean,
        intensityPercent: Float,
        outputProfile: OsUltraOutputProfile = OsUltraOutputProfile.GENERAL_STEREO
    ): OsVirtualSurroundProcessor {
        val processor = OsVirtualSurroundProcessor().apply {
            setEnabled(enabled)
            setIntensityPercent(intensityPercent)
            setOutputProfile(outputProfile)
        }
        val configured = processor.configure(
            AudioProcessor.AudioFormat(SAMPLE_RATE_HZ, CHANNEL_COUNT, C.ENCODING_PCM_16BIT)
        )
        assertEquals(SAMPLE_RATE_HZ, configured.sampleRate)
        assertEquals(CHANNEL_COUNT, configured.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configured.encoding)
        processor.flush()
        return processor
    }

    private fun TenBandEqualizerProcessor.configureAudioProcessor() {
        val configured = configure(
            AudioProcessor.AudioFormat(SAMPLE_RATE_HZ, CHANNEL_COUNT, C.ENCODING_PCM_16BIT)
        )
        assertEquals(SAMPLE_RATE_HZ, configured.sampleRate)
        assertEquals(CHANNEL_COUNT, configured.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, configured.encoding)
        flush()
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
