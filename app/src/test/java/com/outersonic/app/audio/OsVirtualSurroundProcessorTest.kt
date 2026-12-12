package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class OsVirtualSurroundProcessorTest {

    @Test
    fun bypassPreservesStereoPcmExactly() {
        val processor = configuredProcessor(enabled = false)
        val expected = shortArrayOf(0, 1, -1, 4_000, -4_000, 20_000, -20_000, 12_345)
        val input = ByteBuffer.allocateDirect(expected.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        expected.forEach(input::putShort)
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val actual = ShortArray(expected.size) { output.short }

        assertTrue(expected.contentEquals(actual))
        assertTrue(processor.hasReceivedPcmAudio)
    }

    @Test
    fun fullIntensityWidensAnAntiPhaseStereoSignal() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        val input = ByteBuffer.allocateDirect(64 * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(64) {
            input.putShort(10_000.toShort())
            input.putShort((-10_000).toShort())
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val firstLeft = output.short.toInt()

        assertTrue("Expected the stereo side component to widen", firstLeft > 10_000)
        assertTrue(processor.processedFrameCount >= 64L)
    }

    @Test
    fun delayedSideReflectionArrivesAfterFiveMilliseconds() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        val frameCount = 241 // 240 frames at 48 kHz = 5 ms, plus the reflection frame.
        val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(frameCount) { frame ->
            if (frame == 0) {
                input.putShort(10_000)
                input.putShort((-10_000).toShort())
            } else {
                input.putShort(0)
                input.putShort(0)
            }
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val samples = ShortArray(frameCount * 2) { output.short }

        assertEquals(0, samples[239 * 2].toInt())
        assertTrue("Expected a delayed left-side reflection", samples[240 * 2] in 249..251)
        assertTrue("Expected the reflection to remain stereo-opposed", samples[240 * 2 + 1] in -251..-249)
    }

    @Test
    fun delayedSideReflectionPersistsAcrossBuffersAt44100Hz() {
        val processor = OsVirtualSurroundProcessor()
        processor.setEnabled(true)
        processor.setIntensityPercent(100f)
        processor.configure(
            AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        )
        processor.flush()

        val impulse = ByteBuffer.allocateDirect(2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .putShort(10_000)
            .putShort((-10_000).toShort())
        impulse.flip()
        processor.queueInput(impulse)
        processor.getOutput()

        // The delayed impulse must survive the boundary between input buffers.
        val followingFrames = 221 // round(44,100 * 5 ms) = 221 frames.
        val silence = ByteBuffer.allocateDirect(followingFrames * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(followingFrames * 2) { silence.putShort(0) }
        silence.flip()

        processor.queueInput(silence)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val samples = ShortArray(followingFrames * 2) { output.short }

        assertEquals(0, samples[219 * 2].toInt())
        assertTrue("Expected 44.1 kHz delayed reflection across buffers", samples[220 * 2] in 249..251)
        assertTrue(samples[220 * 2 + 1] in -251..-249)
    }

    @Test
    fun stereoFloatPcmIsNotAdvertisedAsSupported() {
        val processor = OsVirtualSurroundProcessor()
        val result = processor.configure(
            AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        )

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, result)
        assertFalse(processor.supportsCurrentPcmFormat)
    }

    @Test
    fun multichannelPcmIsNotAdvertisedAsSupported() {
        val processor = OsVirtualSurroundProcessor()
        val result = processor.configure(
            AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT)
        )

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, result)
        assertFalse(processor.supportsCurrentPcmFormat)
    }

    @Test
    fun monoPcmIsNotAdvertisedAsSupported() {
        val processor = OsVirtualSurroundProcessor()
        val result = processor.configure(
            AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT)
        )

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, result)
        assertFalse(processor.supportsCurrentPcmFormat)
    }

    @Test
    fun intensityIsClampedToSupportedRange() {
        val processor = OsVirtualSurroundProcessor()
        processor.setIntensityPercent(150f)
        assertEquals(100f, processor.snapshot().intensityPercent)

        processor.setIntensityPercent(-10f)
        assertEquals(0f, processor.snapshot().intensityPercent)

        processor.setIntensityPercent(Float.NaN)
        assertEquals(
            OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT,
            processor.snapshot().intensityPercent
        )
    }

    @Test
    fun outputRemainsWithinPcm16RangeAtMaximumLevel() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        val input = ByteBuffer.allocateDirect(32 * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(32) {
            input.putShort(32_000.toShort())
            input.putShort((-32_000).toShort())
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        while (output.remaining() >= Short.SIZE_BYTES) {
            val sample = output.short.toInt()
            assertTrue(sample in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt())
        }
    }


    @Test
    fun centeredMonoSignalRemainsBitExactAtFullScale() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        val expected = ShortArray(128) { index ->
            when (index % 4) {
                0 -> Short.MAX_VALUE
                1 -> Short.MIN_VALUE
                2 -> 12_000
                else -> -12_000
            }.toShort()
        }
        val input = ByteBuffer.allocateDirect(expected.size * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        expected.forEach { sample ->
            input.putShort(sample)
            input.putShort(sample)
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        repeat(expected.size) { index ->
            assertEquals(expected[index], output.short)
            assertEquals(expected[index], output.short)
        }
    }

    @Test
    fun zeroIntensityPreservesStereoPcmExactly() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 0f)
        val expected = shortArrayOf(1_000, -2_000, 3_000, -4_000, 5_000, -6_000)
        val input = ByteBuffer.allocateDirect(expected.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        expected.forEach(input::putShort)
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val actual = ShortArray(expected.size) { output.short }

        assertTrue(expected.contentEquals(actual))
        assertTrue(processor.hasReceivedPcmAudio)
        assertFalse(processor.hasAppliedEffect)
    }

    @Test
    fun reconfigurationClearsPreviousProcessedStatus() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 50f)
        val input = ByteBuffer.allocateDirect(4 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .putShort(1_000)
            .putShort(-1_000)
            .putShort(1_000)
            .putShort(-1_000)
        input.flip()
        processor.queueInput(input)
        assertTrue(processor.hasReceivedPcmAudio)
        processor.getOutput()

        processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        assertFalse(processor.hasReceivedPcmAudio)
        assertFalse(processor.supportsCurrentPcmFormat)
    }


    @Test
    fun effectIsNotReportedAppliedUntilAnEnabledFrameArrives() {
        val processor = configuredProcessor(enabled = false)
        val input = ByteBuffer.allocateDirect(4 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .putShort(1_000)
            .putShort(-1_000)
            .putShort(1_000)
            .putShort(-1_000)
        input.flip()

        processor.queueInput(input)
        processor.getOutput()
        assertTrue(processor.hasReceivedPcmAudio)
        assertFalse(processor.hasAppliedEffect)

        processor.setEnabled(true)
        assertFalse(processor.hasAppliedEffect)

        val nextInput = ByteBuffer.allocateDirect(4 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .putShort(1_000)
            .putShort(-1_000)
            .putShort(1_000)
            .putShort(-1_000)
        nextInput.flip()
        processor.queueInput(nextInput)

        assertTrue(processor.hasAppliedEffect)
    }


    @Test
    fun monoFoldDownPreservesOriginalMidChannelWhenSurroundIsEnabled() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        val sampleRate = 48_000
        val frameCount = 4_800
        val inputLeft = ShortArray(frameCount)
        val inputRight = ShortArray(frameCount)
        val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())

        repeat(frameCount) { frame ->
            val time = frame.toDouble() / sampleRate
            val left = (
                7_000.0 * sin(2.0 * PI * 440.0 * time) +
                    2_000.0 * sin(2.0 * PI * 2_200.0 * time)
                ).roundToInt().toShort()
            val right = (
                5_000.0 * sin(2.0 * PI * 330.0 * time) -
                    2_500.0 * sin(2.0 * PI * 1_100.0 * time)
                ).roundToInt().toShort()
            inputLeft[frame] = left
            inputRight[frame] = right
            input.putShort(left)
            input.putShort(right)
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())

        repeat(frameCount) { frame ->
            val outputLeft = output.short.toInt()
            val outputRight = output.short.toInt()
            val inputMidSum = inputLeft[frame].toInt() + inputRight[frame].toInt()
            val outputMidSum = outputLeft + outputRight
            assertTrue(
                "Mono fold-down must preserve the mid channel at frame $frame: " +
                    "input=$inputMidSum, output=$outputMidSum",
                abs(outputMidSum - inputMidSum) <= 2
            )
        }
    }

    @Test
    fun sideResponseMatchesBoundedWideningAcrossTheAudioBand() {
        val sampleRate = 48_000
        val frameCount = sampleRate
        val frequenciesHz = listOf(100.0, 250.0, 1_000.0, 5_000.0, 10_000.0)

        frequenciesHz.forEach { frequencyHz ->
            val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
            val inputSamples = ShortArray(frameCount)
            val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())

            repeat(frameCount) { frame ->
                val phase = 2.0 * PI * frequencyHz * frame / sampleRate
                val sample = (5_000.0 * sin(phase)).roundToInt().toShort()
                inputSamples[frame] = sample
                input.putShort(sample)
                input.putShort((-sample.toInt()).toShort())
            }
            input.flip()

            processor.queueInput(input)
            val output = processor.getOutput().order(ByteOrder.nativeOrder())
            val outputSamples = ShortArray(frameCount) {
                val left = output.short
                output.short // Consume the opposite-polarity right channel.
                left
            }
            val analysisStartFrame = sampleRate / 5 // Ignore the initial delay-buffer fill.
            val measuredGain = estimatePeakAmplitude(
                outputSamples, sampleRate, frequencyHz, analysisStartFrame
            ) / estimatePeakAmplitude(
                inputSamples, sampleRate, frequencyHz, analysisStartFrame
            )

            // v1 uses 1.45x side width plus a 0.025x reflection delayed by 5 ms.
            val delayPhase = 2.0 * PI * frequencyHz * 0.005
            val expectedReal = 1.45 + 0.025 * cos(delayPhase)
            val expectedImaginary = 0.025 * sin(delayPhase)
            val expectedGain = sqrt(
                expectedReal * expectedReal + expectedImaginary * expectedImaginary
            )

            assertEquals(
                "Side response at $frequencyHz Hz should match the bounded v1 design",
                expectedGain,
                measuredGain,
                0.0025
            )
            assertTrue(measuredGain in 1.42..1.48)
        }
    }

    @Test
    fun activeSurroundOutputStaysBelowItsPcm16SoftClipCeiling() {
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        val frameCount = 64
        val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(frameCount) {
            input.putShort(32_760)
            input.putShort((-32_760).toShort())
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val declaredCeiling = (0.995 * Short.MAX_VALUE * 32768.0 / 32767.0).roundToInt()
        var maximumAbsoluteSample = 0

        while (output.remaining() >= Short.SIZE_BYTES) {
            maximumAbsoluteSample = maxOf(
                maximumAbsoluteSample,
                abs(output.short.toInt())
            )
        }

        assertTrue(
            "Active OS ULTRA output must remain under its documented PCM16 soft-clip ceiling",
            maximumAbsoluteSample <= declaredCeiling
        )
    }

    private fun estimatePeakAmplitude(
        samples: ShortArray,
        sampleRate: Int,
        frequencyHz: Double,
        startFrame: Int
    ): Double {
        val analysedFrames = samples.size - startFrame
        var sineProjection = 0.0
        var cosineProjection = 0.0

        for (frame in startFrame until samples.size) {
            val phase = 2.0 * PI * frequencyHz * frame / sampleRate
            val sample = samples[frame].toDouble()
            sineProjection += sample * sin(phase)
            cosineProjection += sample * cos(phase)
        }

        return 2.0 / analysedFrames * sqrt(
            sineProjection * sineProjection + cosineProjection * cosineProjection
        )
    }

    private fun configuredProcessor(
        enabled: Boolean,
        intensityPercent: Float = OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT
    ): OsVirtualSurroundProcessor {
        val processor = OsVirtualSurroundProcessor()
        processor.setEnabled(enabled)
        processor.setIntensityPercent(intensityPercent)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        return processor
    }
}
