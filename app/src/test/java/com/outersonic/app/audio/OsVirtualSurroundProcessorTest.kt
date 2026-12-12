package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
