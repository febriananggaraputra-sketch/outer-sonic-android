package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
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

        assertEquals("The direct path must have no extra frame latency", 14_500, samples[0].toInt())
        assertEquals("The direct path must preserve stereo polarity", -14_500, samples[1].toInt())
        assertEquals("The processor must preserve the input frame count", frameCount * 2, samples.size)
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
    fun applySettingsSnapshotRestoresOutputProfileWithOtherSettingsAtomically() {
        val processor = OsVirtualSurroundProcessor()
        var observerCalls = 0
        var observed: OsVirtualSurroundProcessor.Settings? = null
        processor.onSettingsChanged = { updated ->
            observerCalls++
            observed = updated
        }
        val saved = OsVirtualSurroundProcessor.Settings(
            enabled = true,
            intensityPercent = 62f,
            outputProfile = OsUltraOutputProfile.HEADPHONES_TWS
        )

        processor.applySettingsSnapshot(saved)

        assertEquals(saved, processor.snapshot())
        assertEquals(saved, observed)
        assertEquals(1, observerCalls)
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
    fun sideResponseMatchesBoundedModelAcrossProfilesAndAudibleBand() {
        val sampleRate = 48_000
        val frameCount = sampleRate / 4
        val analysisStartFrame = sampleRate / 10
        val delayFrames = (sampleRate * 0.005f).roundToInt()
        val frequenciesHz = listOf(
            20.0, 40.0, 60.0, 80.0, 100.0, 140.0,
            200.0, 280.0, 400.0, 560.0, 800.0, 1_000.0,
            1_400.0, 2_000.0, 2_800.0, 4_000.0, 5_600.0,
            8_000.0, 10_000.0, 12_000.0, 14_000.0, 16_000.0,
            18_000.0, 20_000.0
        )
        val intensityLevels = listOf(40f, 100f)

        OsUltraOutputProfile.values().forEach { profile ->
            intensityLevels.forEach { intensityPercent ->
                val processor = OsVirtualSurroundProcessor().apply {
                    setEnabled(true)
                    setIntensityPercent(intensityPercent)
                    setOutputProfile(profile)
                }
                val configured = processor.configure(
                    AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
                )
                assertEquals(sampleRate, configured.sampleRate)
                assertEquals(2, configured.channelCount)
                assertEquals(C.ENCODING_PCM_16BIT, configured.encoding)

                frequenciesHz.forEach { frequencyHz ->
                    // Reset the reflection history so every point is an independent
                    // steady-state measurement of the same digital transfer path.
                    processor.flush()
                    val inputSamples = ShortArray(frameCount)
                    val input = ByteBuffer.allocateDirect(
                        frameCount * 2 * Short.SIZE_BYTES
                    ).order(ByteOrder.nativeOrder())

                    repeat(frameCount) { frame ->
                        val phase = 2.0 * PI * frequencyHz * frame / sampleRate
                        val sample = (6_000.0 * sin(phase)).roundToInt().toShort()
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

                    val measuredGain = estimatePeakAmplitude(
                        outputSamples, sampleRate, frequencyHz, analysisStartFrame
                    ) / estimatePeakAmplitude(
                        inputSamples, sampleRate, frequencyHz, analysisStartFrame
                    )

                    val intensity = intensityPercent / 100.0
                    val widthAddition = profile.maxStereoWidthAddition.toDouble() * intensity
                    val reflection = profile.maxEarlyReflection.toDouble() * intensity
                    val delayPhase = 2.0 * PI * frequencyHz *
                        delayFrames.toDouble() / sampleRate
                    val expectedReal = 1.0 + widthAddition +
                        reflection * cos(delayPhase)
                    val expectedImaginary = reflection * sin(delayPhase)
                    val expectedGain = sqrt(
                        expectedReal * expectedReal +
                            expectedImaginary * expectedImaginary
                    )

                    assertEquals(
                        "Side response for ${profile.name} at ${intensityPercent}% " +
                            "and ${frequencyHz} Hz must match the bounded delay model",
                        expectedGain,
                        measuredGain,
                        0.003
                    )
                    assertTrue(
                        "Low-level sweep fixture must not activate side limiting: " +
                            "${profile.name}, ${intensityPercent}%, ${frequencyHz} Hz, " +
                            "reduction=${processor.sideLimiterGainReductionDb} dB",
                        processor.sideLimiterGainReductionDb > -0.0001f
                    )
                }
            }
        }
    }

    @Test
    fun activeSurroundOutputStaysWithinSideLimiterSamplePeakCeiling() {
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
        val declaredCeiling = (0.95 * Short.MAX_VALUE * 32768.0 / 32767.0).roundToInt()
        var maximumAbsoluteSample = 0

        while (output.remaining() >= Short.SIZE_BYTES) {
            maximumAbsoluteSample = maxOf(
                maximumAbsoluteSample,
                abs(output.short.toInt())
            )
        }

        assertTrue(
            "Active OS ULTRA output must remain within its 0.95 PCM16 sample-peak ceiling",
            maximumAbsoluteSample <= declaredCeiling
        )
    }

    @Test
    fun sideLimiterKeepsSamplePeaksBelowCeilingAndPreservesMidFoldDown() {
        val sampleRate = 48_000
        val frameCount = 4_800
        val inputLeft = ShortArray(frameCount)
        val inputRight = ShortArray(frameCount)
        val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())

        repeat(frameCount) { frame ->
            val time = frame.toDouble() / sampleRate
            val mid = (10_485.0 * sin(2.0 * PI * 440.0 * time + 0.1)).roundToInt()
            val side = (19_005.0 * sin(2.0 * PI * 1_137.0 * time + 0.6)).roundToInt()
            val left = (mid + side).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            val right = (mid - side).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            inputLeft[frame] = left
            inputRight[frame] = right
            input.putShort(left)
            input.putShort(right)
        }
        input.flip()

        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val limiterCeiling = (0.95f * Short.MAX_VALUE).roundToInt() + 1
        var maximumAbsoluteSample = 0
        var inputSideEnergy = 0.0
        var outputSideEnergy = 0.0

        repeat(frameCount) { frame ->
            val outputLeft = output.short.toInt()
            val outputRight = output.short.toInt()
            maximumAbsoluteSample = maxOf(
                maximumAbsoluteSample,
                abs(outputLeft),
                abs(outputRight)
            )
            val inputMidSum = inputLeft[frame].toInt() + inputRight[frame].toInt()
            val outputMidSum = outputLeft + outputRight
            assertTrue(
                "Side limiting must not alter the mono fold-down at frame $frame",
                abs(outputMidSum - inputMidSum) <= 2
            )

            val inputSide = (inputLeft[frame].toInt() - inputRight[frame].toInt()) * 0.5
            val outputSide = (outputLeft - outputRight) * 0.5
            inputSideEnergy += inputSide * inputSide
            outputSideEnergy += outputSide * outputSide
        }

        val sideRmsGain = sqrt(outputSideEnergy / inputSideEnergy)
        assertTrue(
            "Widened sample peaks must stay within the PCM16 side-headroom ceiling: $maximumAbsoluteSample",
            maximumAbsoluteSample <= limiterCeiling
        )
        assertTrue(
            "The side channel should retain some widening where headroom remains: $sideRmsGain",
            sideRmsGain > 1.02
        )
        assertTrue(
            "The side limiter must report gain reduction on this high-level fixture",
            processor.sideLimiterGainReductionDb < 0f
        )
    }

    @Test
    fun sideLimiterRecoversAfterPeakHoldWithoutChangingTheMidChannel() {
        val sampleRate = 48_000
        val highFrames = sampleRate / 10
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        val highInput = ByteBuffer.allocateDirect(highFrames * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(highFrames) { frame ->
            val sample = (31_000.0 * sin(2.0 * PI * 100.0 * frame / sampleRate))
                .roundToInt().toShort()
            highInput.putShort(sample)
            highInput.putShort((-sample.toInt()).toShort())
        }
        highInput.flip()
        processor.queueInput(highInput)
        processor.getOutput()

        val lowFrames = sampleRate
        val lowLeft = ShortArray(lowFrames)
        val lowRight = ShortArray(lowFrames)
        val lowInput = ByteBuffer.allocateDirect(lowFrames * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(lowFrames) { frame ->
            val sample = (4_000.0 * sin(2.0 * PI * 997.0 * frame / sampleRate))
                .roundToInt().toShort()
            lowLeft[frame] = sample
            lowRight[frame] = (-sample.toInt()).toShort()
            lowInput.putShort(lowLeft[frame])
            lowInput.putShort(lowRight[frame])
        }
        lowInput.flip()
        processor.queueInput(lowInput)

        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val outputLeft = ShortArray(lowFrames)
        val outputRight = ShortArray(lowFrames)
        repeat(lowFrames) { frame ->
            outputLeft[frame] = output.short
            outputRight[frame] = output.short
        }

        val windowFrames = sampleRate / 10
        val sideGainByWindow = (0 until 10).map { window ->
            val start = window * windowFrames
            var inputEnergy = 0.0
            var outputEnergy = 0.0
            for (frame in start until start + windowFrames) {
                val inputSide = (lowLeft[frame].toInt() - lowRight[frame].toInt()) * 0.5
                val outputSide = (outputLeft[frame].toInt() - outputRight[frame].toInt()) * 0.5
                inputEnergy += inputSide * inputSide
                outputEnergy += outputSide * outputSide
            }
            sqrt(outputEnergy / inputEnergy)
        }

        assertTrue(
            "Side width should recover gradually after the 200 ms hold: $sideGainByWindow",
            sideGainByWindow.zipWithNext().all { (previous, next) -> next >= previous - 0.01 }
        )
        assertTrue(
            "The final 100 ms should recover close to the un-limited v1 width: $sideGainByWindow",
            sideGainByWindow.last() > 1.35
        )
    }

    @Test
    fun liveIntensityChangesAreSmoothedAcrossAudioFrames() {
        val sampleRate = 48_000
        val warmupFrames = sampleRate / 10
        val processor = configuredProcessor(enabled = true, intensityPercent = 40f)
        val warmup = ByteBuffer.allocateDirect(warmupFrames * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(warmupFrames) { frame ->
            val sample = (4_000.0 * sin(2.0 * PI * 997.0 * frame / sampleRate))
                .roundToInt().toShort()
            warmup.putShort(sample)
            warmup.putShort((-sample.toInt()).toShort())
        }
        warmup.flip()
        processor.queueInput(warmup)
        processor.getOutput()

        processor.setIntensityPercent(100f)
        val measuredFrames = sampleRate
        val inputLeft = ShortArray(measuredFrames)
        val inputRight = ShortArray(measuredFrames)
        val measuredInput = ByteBuffer.allocateDirect(measuredFrames * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(measuredFrames) { frame ->
            val sample = (4_000.0 * sin(2.0 * PI * 997.0 * frame / sampleRate))
                .roundToInt().toShort()
            inputLeft[frame] = sample
            inputRight[frame] = (-sample.toInt()).toShort()
            measuredInput.putShort(inputLeft[frame])
            measuredInput.putShort(inputRight[frame])
        }
        measuredInput.flip()
        processor.queueInput(measuredInput)

        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val outputLeft = ShortArray(measuredFrames)
        val outputRight = ShortArray(measuredFrames)
        repeat(measuredFrames) { frame ->
            outputLeft[frame] = output.short
            outputRight[frame] = output.short
        }

        val windowFrames = sampleRate / 100
        val widthByWindow = (0 until measuredFrames / windowFrames).map { window ->
            val start = window * windowFrames
            var inputEnergy = 0.0
            var outputEnergy = 0.0
            for (frame in start until start + windowFrames) {
                val inputSide = (inputLeft[frame].toInt() - inputRight[frame].toInt()) * 0.5
                val outputSide = (outputLeft[frame].toInt() - outputRight[frame].toInt()) * 0.5
                inputEnergy += inputSide * inputSide
                outputEnergy += outputSide * outputSide
            }
            sqrt(outputEnergy / inputEnergy)
        }

        assertTrue(
            "Intensity must ramp without a hard step: $widthByWindow",
            widthByWindow.zipWithNext().all { (previous, next) -> next >= previous - 0.01 }
        )
        assertTrue("The first 10 ms window should still be ramping: $widthByWindow",
            widthByWindow.first() < 1.35)
        assertTrue("The 100 ms window should be close to full width: $widthByWindow",
            widthByWindow[9] > 1.40)
    }

    @Test
    fun sideLimiterDoesNotIncreaseAnExistingMidPeakAboveItsCeiling() {
        val sampleRate = 48_000
        val frameCount = sampleRate / 10
        val inputLeft = ShortArray(frameCount)
        val inputRight = ShortArray(frameCount)
        val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())

        repeat(frameCount) { frame ->
            val time = frame.toDouble() / sampleRate
            val mid = (32_440.0 * sin(2.0 * PI * 1_000.0 * time)).roundToInt()
            val side = (163.0 * sin(2.0 * PI * 1_500.0 * time + 0.3)).roundToInt()
            val left = (mid + side).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            val right = (mid - side).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            inputLeft[frame] = left
            inputRight[frame] = right
            input.putShort(left)
            input.putShort(right)
        }
        input.flip()

        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        var inputPeak = 0
        var outputPeak = 0

        repeat(frameCount) { frame ->
            val outputLeft = output.short.toInt()
            val outputRight = output.short.toInt()
            inputPeak = maxOf(
                inputPeak,
                abs(inputLeft[frame].toInt()),
                abs(inputRight[frame].toInt())
            )
            outputPeak = maxOf(outputPeak, abs(outputLeft), abs(outputRight))
            assertTrue(
                "The spatial limiter must not change the existing mid sample at frame $frame",
                abs((outputLeft + outputRight) -
                    (inputLeft[frame].toInt() + inputRight[frame].toInt())) <= 2
            )
        }

        assertTrue(
            "When the incoming mid already exceeds 0.95, OS ULTRA must not add another peak: " +
                "input=$inputPeak output=$outputPeak",
            outputPeak <= inputPeak + 1
        )
    }

    @Test
    fun settledHighLevelStereoToneRemainsLowDistortionUnderSideLimiter() {
        val sampleRate = 48_000
        val frequencyHz = 1_000.0
        val frameCount = sampleRate / 2
        val amplitude = 24_000.0
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)

        fun toneBlock(startFrame: Int): ByteBuffer {
            val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
            repeat(frameCount) { frame ->
                val sample = (
                    amplitude * sin(
                        2.0 * PI * frequencyHz * (startFrame + frame) / sampleRate
                    )
                    ).roundToInt().toShort()
                input.putShort(sample)
                input.putShort((-sample.toInt()).toShort())
            }
            input.flip()
            return input
        }

        // Let the side limiter acquire its stable gain before measuring the tone.
        processor.queueInput(toneBlock(startFrame = 0))
        processor.getOutput()
        processor.queueInput(toneBlock(startFrame = frameCount))
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val leftChannel = ShortArray(frameCount)
        repeat(frameCount) { frame ->
            leftChannel[frame] = output.short
            output.short // Skip the right-channel sample for this same frame.
        }

        val fundamentalAmplitude = estimatePeakAmplitude(
            leftChannel, sampleRate, frequencyHz, startFrame = 0
        )
        val harmonicPower = (2..10).sumOf { harmonic ->
            val harmonicAmplitude = estimatePeakAmplitude(
                leftChannel,
                sampleRate,
                frequencyHz * harmonic,
                startFrame = 0
            )
            harmonicAmplitude * harmonicAmplitude
        }
        val thdDb = 20.0 * log10(sqrt(harmonicPower) / fundamentalAmplitude)

        assertTrue(
            "Settled side limiting should retain a low-distortion tone; " +
                "THD H2-H10=$thdDb dBc, gain reduction=${processor.sideLimiterGainReductionDb} dB",
            thdDb < -65.0
        )
        assertTrue(
            "The sample-peak headroom controller should remain engaged for this fixture",
            processor.sideLimiterGainReductionDb < -0.5f
        )
    }
    @Test
    fun stereoCorrelationAndPerChannelLevelChangeMatchBoundedV1Model() {
        val sampleRate = 48_000
        val frameCount = 4_800
        val midFrequencyHz = 400.0
        val sideFrequencyHz = 1_200.0
        val componentPeak = 5_000.0
        val analysisStartFrame = (sampleRate * 0.005).toInt()

        listOf(40f, 100f).forEach { intensityPercent ->
            val processor = configuredProcessor(
                enabled = true,
                intensityPercent = intensityPercent
            )
            val inputLeft = ShortArray(frameCount)
            val inputRight = ShortArray(frameCount)
            val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())

            repeat(frameCount) { frame ->
                val time = frame.toDouble() / sampleRate
                val mid = (
                    componentPeak * sin(2.0 * PI * midFrequencyHz * time)
                    ).roundToInt()
                val side = (
                    componentPeak * sin(2.0 * PI * sideFrequencyHz * time)
                    ).roundToInt()
                val left = (mid + side).toShort()
                val right = (mid - side).toShort()
                inputLeft[frame] = left
                inputRight[frame] = right
                input.putShort(left)
                input.putShort(right)
            }
            input.flip()

            processor.queueInput(input)
            val output = processor.getOutput().order(ByteOrder.nativeOrder())
            val outputLeft = ShortArray(frameCount)
            val outputRight = ShortArray(frameCount)
            repeat(frameCount) { frame ->
                outputLeft[frame] = output.short
                outputRight[frame] = output.short
            }

            val inputCorrelation = estimateCorrelation(
                inputLeft, inputRight, analysisStartFrame
            )
            val outputCorrelation = estimateCorrelation(
                outputLeft, outputRight, analysisStartFrame
            )
            val inputRms = (
                estimateRms(inputLeft, analysisStartFrame) +
                    estimateRms(inputRight, analysisStartFrame)
                ) / 2.0
            val outputRms = (
                estimateRms(outputLeft, analysisStartFrame) +
                    estimateRms(outputRight, analysisStartFrame)
                ) / 2.0
            val measuredRmsGain = outputRms / inputRms

            // The 1,200 Hz side tone completes six cycles in the 5 ms
            // reflection delay, so the direct width and reflection are in phase.
            val intensity = intensityPercent / 100.0
            val delayPhase = 2.0 * PI * sideFrequencyHz * 0.005
            val expectedSideReal = 1.0 + 0.45 * intensity +
                0.025 * intensity * cos(delayPhase)
            val expectedSideImaginary = 0.025 * intensity * sin(delayPhase)
            val expectedSideGain = sqrt(
                expectedSideReal * expectedSideReal +
                    expectedSideImaginary * expectedSideImaginary
            )
            val expectedCorrelation = (1.0 - expectedSideGain * expectedSideGain) /
                (1.0 + expectedSideGain * expectedSideGain)
            val expectedRmsGain = sqrt(
                (1.0 + expectedSideGain * expectedSideGain) / 2.0
            )

            assertTrue(
                "The synthetic mid/side fixture should begin effectively uncorrelated",
                abs(inputCorrelation) < 0.002
            )
            assertEquals(
                "Stereo correlation at $intensityPercent% must match the v1 width model",
                expectedCorrelation,
                outputCorrelation,
                0.002
            )
            assertEquals(
                "Per-channel RMS change at $intensityPercent% must match the v1 model",
                expectedRmsGain,
                measuredRmsGain,
                0.002
            )
            assertTrue(
                "OS ULTRA widening should measurably lower this fixture's channel correlation",
                outputCorrelation < inputCorrelation
            )
        }
    }

    private fun estimateCorrelation(
        leftSamples: ShortArray,
        rightSamples: ShortArray,
        startFrame: Int
    ): Double {
        val analysedFrames = leftSamples.size - startFrame
        var leftMean = 0.0
        var rightMean = 0.0
        for (frame in startFrame until leftSamples.size) {
            leftMean += leftSamples[frame].toDouble()
            rightMean += rightSamples[frame].toDouble()
        }
        leftMean /= analysedFrames
        rightMean /= analysedFrames

        var covariance = 0.0
        var leftEnergy = 0.0
        var rightEnergy = 0.0
        for (frame in startFrame until leftSamples.size) {
            val left = leftSamples[frame].toDouble() - leftMean
            val right = rightSamples[frame].toDouble() - rightMean
            covariance += left * right
            leftEnergy += left * left
            rightEnergy += right * right
        }

        return covariance / sqrt(leftEnergy * rightEnergy)
    }

    private fun estimateRms(samples: ShortArray, startFrame: Int): Double {
        val analysedFrames = samples.size - startFrame
        var sumSquares = 0.0
        for (frame in startFrame until samples.size) {
            val sample = samples[frame].toDouble()
            sumSquares += sample * sample
        }
        return sqrt(sumSquares / analysedFrames)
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

    @Test
    fun outputProfilesProduceDistinctBoundedSideResponses() {
        val sampleRate = 48_000
        val frameCount = sampleRate / 2
        val frequencyHz = 1_000.0
        val measuredGains = OsUltraOutputProfile.values().associateWith { profile ->
            val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
            processor.setOutputProfile(profile)
            val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
            repeat(frameCount) { frame ->
                val sample = (4_000.0 * sin(
                    2.0 * PI * frequencyHz * frame / sampleRate
                )).roundToInt().toShort()
                input.putShort(sample)
                input.putShort((-sample.toInt()).toShort())
            }
            input.flip()
            processor.queueInput(input)
            val output = processor.getOutput().order(ByteOrder.nativeOrder())
            val outputLeft = ShortArray(frameCount) {
                val left = output.short
                output.short
                left
            }
            val inputLeft = ShortArray(frameCount) { frame ->
                (4_000.0 * sin(2.0 * PI * frequencyHz * frame / sampleRate))
                    .roundToInt().toShort()
            }
            val startFrame = sampleRate / 5
            estimatePeakAmplitude(outputLeft, sampleRate, frequencyHz, startFrame) /
                estimatePeakAmplitude(inputLeft, sampleRate, frequencyHz, startFrame)
        }

        OsUltraOutputProfile.values().forEach { profile ->
            val expected = 1.0 + profile.maxStereoWidthAddition + profile.maxEarlyReflection
            assertEquals(
                "${profile.label} must use its documented bounded side-response candidate",
                expected,
                measuredGains.getValue(profile),
                0.003
            )
        }
        assertTrue(
            "The original General Stereo response must remain the widest candidate",
            measuredGains.getValue(OsUltraOutputProfile.GENERAL_STEREO) >
                measuredGains.getValue(OsUltraOutputProfile.HEADPHONES_TWS)
        )
        assertTrue(
            "The Headphones / TWS response must remain wider than Stereo Speakers",
            measuredGains.getValue(OsUltraOutputProfile.HEADPHONES_TWS) >
                measuredGains.getValue(OsUltraOutputProfile.STEREO_SPEAKERS)
        )
    }

    @Test
    fun outputProfileChangesAreSmoothedAcrossAudioFrames() {
        val sampleRate = 48_000
        val warmupFrames = sampleRate / 10
        val measuredFrames = sampleRate / 5
        val frequencyHz = 997.0
        val processor = configuredProcessor(enabled = true, intensityPercent = 100f)

        fun toneBlock(startFrame: Int, frameCount: Int): ByteBuffer {
            val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
            repeat(frameCount) { frame ->
                val sample = (4_000.0 * sin(
                    2.0 * PI * frequencyHz * (startFrame + frame) / sampleRate
                )).roundToInt().toShort()
                input.putShort(sample)
                input.putShort((-sample.toInt()).toShort())
            }
            input.flip()
            return input
        }

        processor.queueInput(toneBlock(0, warmupFrames))
        processor.getOutput()
        processor.setOutputProfile(OsUltraOutputProfile.STEREO_SPEAKERS)
        processor.queueInput(toneBlock(warmupFrames, measuredFrames))
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val outputLeft = ShortArray(measuredFrames) {
            val left = output.short
            output.short
            left
        }
        val inputLeft = ShortArray(measuredFrames) { frame ->
            (4_000.0 * sin(
                2.0 * PI * frequencyHz * (warmupFrames + frame) / sampleRate
            )).roundToInt().toShort()
        }

        val windowFrames = sampleRate / 100
        fun projectedAmplitude(samples: ShortArray, startFrame: Int): Double {
            var sineProjection = 0.0
            var cosineProjection = 0.0
            for (frame in startFrame until startFrame + windowFrames) {
                val absoluteFrame = warmupFrames + frame
                val phase = 2.0 * PI * frequencyHz * absoluteFrame / sampleRate
                val sample = samples[frame].toDouble()
                sineProjection += sample * sin(phase)
                cosineProjection += sample * cos(phase)
            }
            return 2.0 / windowFrames * sqrt(
                sineProjection * sineProjection + cosineProjection * cosineProjection
            )
        }

        val gainByWindow = (0 until measuredFrames / windowFrames).map { window ->
            val start = window * windowFrames
            projectedAmplitude(outputLeft, start) / projectedAmplitude(inputLeft, start)
        }
        assertTrue(
            "Changing the output profile must ramp down without a hard stereo-width step: $gainByWindow",
            gainByWindow.zipWithNext().all { (previous, next) -> next <= previous + 0.015 }
        )
        assertTrue(
            "The first 10 ms window must retain part of the previous wider profile: $gainByWindow",
            gainByWindow.first() > 1.38
        )
        assertTrue(
            "Later windows must approach the stereo-speaker candidate: $gainByWindow",
            gainByWindow.last() < 1.36
        )
    }

    @Test
    fun enablingOsUltraDoesNotChangeTheSelectedEqualizerPreset() {
        val equalizer = TenBandEqualizerProcessor()
        equalizer.applyPreset(EqualizerPreset.BALANCED_DAILY)
        val selectedEqBefore = equalizer.snapshot()

        val surround = OsVirtualSurroundProcessor()
        surround.setEnabled(true)
        surround.setIntensityPercent(62f)

        assertEquals(
            "OS ULTRA must be an independent spatial stage, not an EQ bypass/reset",
            selectedEqBefore,
            equalizer.snapshot()
        )
        assertTrue(surround.snapshot().enabled)
        assertEquals(62f, surround.snapshot().intensityPercent, 0.0001f)
    }

    @Test
    fun compositeHighLevelOsUltraOutputMatches48KhzTruePeakRegressionEnvelope() {
        data class Tone(
            val frequencyHz: Double,
            val amplitude: Double,
            val phaseRadians: Double
        )
        data class Fixture(
            val name: String,
            val truePeakRegressionCeiling: Float,
            val mid: List<Tone>,
            val side: List<Tone>
        )

        val sampleRate = 48_000
        val frameCount = sampleRate
        val fixtures = listOf(
            Fixture(
                "mid low + side multitone",
                0.965f,
                listOf(Tone(440.0, 0.18, 0.1), Tone(1_200.0, 0.10, 1.3)),
                listOf(Tone(997.0, 0.55, 0.4), Tone(5_000.0, 0.20, 2.0), Tone(11_000.0, 0.08, 0.9))
            ),
            Fixture(
                "wide high-frequency",
                1.030f,
                listOf(Tone(300.0, 0.12, 0.8), Tone(2_500.0, 0.18, 0.4)),
                listOf(Tone(3_500.0, 0.42, 0.9), Tone(9_000.0, 0.28, 2.1), Tone(15_000.0, 0.08, 1.7))
            ),
            Fixture(
                "mid-heavy near headroom",
                0.986f,
                listOf(Tone(120.0, 0.38, 0.2), Tone(1_600.0, 0.25, 1.2)),
                listOf(Tone(700.0, 0.30, 0.7), Tone(5_000.0, 0.20, 1.0))
            ),
            Fixture(
                "high side near headroom",
                0.977f,
                listOf(Tone(1_000.0, 0.10, 0.6)),
                listOf(Tone(440.0, 0.55, 0.1), Tone(5_000.0, 0.22, 1.7), Tone(12_000.0, 0.08, 2.3))
            ),
            Fixture(
                "dense mixed",
                1.070f,
                listOf(Tone(260.0, 0.17, 0.1), Tone(900.0, 0.14, 2.4), Tone(4_000.0, 0.08, 0.7)),
                listOf(Tone(600.0, 0.28, 1.8), Tone(3_200.0, 0.27, 0.3), Tone(8_100.0, 0.18, 2.0), Tone(14_500.0, 0.07, 0.8))
            )
        )

        fixtures.forEach { fixture ->
            val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
            repeat(frameCount) { frame ->
                val time = frame.toDouble() / sampleRate
                val mid = fixture.mid.sumOf { tone ->
                    tone.amplitude * sin(2.0 * PI * tone.frequencyHz * time + tone.phaseRadians)
                }
                val side = fixture.side.sumOf { tone ->
                    tone.amplitude * sin(2.0 * PI * tone.frequencyHz * time + tone.phaseRadians)
                }
                val left = ((mid + side) * 32768.0)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                val right = ((mid - side) * 32768.0)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                input.putShort(left)
                input.putShort(right)
            }
            input.flip()

            val processor = configuredProcessor(enabled = true, intensityPercent = 100f)
            processor.queueInput(input)
            val output = processor.getOutput().order(ByteOrder.nativeOrder())
            val leftSamples = FloatArray(frameCount)
            val rightSamples = FloatArray(frameCount)
            repeat(frameCount) { frame ->
                leftSamples[frame] = output.short.toFloat() / 32768f
                rightSamples[frame] = output.short.toFloat() / 32768f
            }

            val leftMeter = OversampledTruePeakMeter(channelCount = 1)
            val leftBlock = leftMeter.processInterleavedPcm(leftSamples)
            val leftTail = leftMeter.finish()
            val rightMeter = OversampledTruePeakMeter(channelCount = 1)
            val rightBlock = rightMeter.processInterleavedPcm(rightSamples)
            val rightTail = rightMeter.finish()

            val maximumSamplePeak = maxOf(leftBlock.samplePeak, rightBlock.samplePeak)
            val maximumTruePeak = maxOf(
                leftBlock.truePeak,
                leftTail.truePeak,
                rightBlock.truePeak,
                rightTail.truePeak
            )

            assertTrue(
                "${fixture.name}: active OS ULTRA sample peak exceeded the 0.95 side-headroom target: $maximumSamplePeak",
                maximumSamplePeak <= 0.951f
            )
            assertTrue(
                "${fixture.name}: the 4x FIR true peak was not at least the measured sample peak",
                maximumTruePeak >= maximumSamplePeak
            )
            assertTrue(
                "${fixture.name}: 4x FIR true peak exceeded the recorded fixture regression envelope " +
                    "(<= ${fixture.truePeakRegressionCeiling}): $maximumTruePeak",
                maximumTruePeak <= fixture.truePeakRegressionCeiling
            )
        }
    }

    @Test
    fun premiumPresetSceneDrivesItsConfiguredIntensityIntoPcmOutput() {
        val processor = OsVirtualSurroundProcessor().apply {
            setOutputProfile(OsUltraOutputProfile.HEADPHONES_TWS)
            setEnabled(false)
            setIntensityPercent(0f)
        }
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        assertTrue(processor.applyPresetScene(EqualizerPreset.REMIX_PULSE_PRO))

        val frameCount = 4_800
        val inputLeft = ShortArray(frameCount)
        val input = ByteBuffer.allocateDirect(frameCount * 2 * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        repeat(frameCount) { frame ->
            val sample = (8_000.0 * sin(2.0 * PI * 1_000.0 * frame / 48_000.0))
                .roundToInt()
                .toShort()
            inputLeft[frame] = sample
            input.putShort(sample)
            input.putShort((-sample.toInt()).toShort())
        }
        input.flip()

        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val outputLeft = ShortArray(frameCount) {
            val left = output.short
            output.short // Consume the paired right-channel sample.
            left
        }

        assertTrue("The applied Premium scene must process active PCM frames", processor.hasAppliedEffect)

        val analysisStartFrame = frameCount - 960
        var inputEnergy = 0.0
        var outputEnergy = 0.0
        for (frame in analysisStartFrame until frameCount) {
            val source = inputLeft[frame].toDouble()
            val processed = outputLeft[frame].toDouble()
            inputEnergy += source * source
            outputEnergy += processed * processed
        }
        val leftChannelRmsRatio = sqrt(outputEnergy / inputEnergy)

        assertTrue(
            "The 24% Remix Pulse scene on the Headphones / TWS profile must produce its bounded " +
                "stereo-side gain (measured RMS ratio=$leftChannelRmsRatio)",
            leftChannelRmsRatio in 1.07..1.12
        )
    }

    @Test
    fun premiumPresetSceneAppliesItsIntensityAndPreservesTheSelectedOutputProfile() {
        val processor = configuredProcessor(enabled = false, intensityPercent = 62f)
        processor.setOutputProfile(OsUltraOutputProfile.HEADPHONES_TWS)
        var observerCalls = 0
        var observed: OsVirtualSurroundProcessor.Settings? = null
        processor.onSettingsChanged = { settings ->
            observerCalls += 1
            observed = settings
        }

        assertTrue(processor.applyPresetScene(EqualizerPreset.REMIX_PULSE_PRO))

        val updated = processor.snapshot()
        assertTrue(updated.enabled)
        assertEquals(24f, updated.intensityPercent, 0.0001f)
        assertEquals(OsUltraOutputProfile.HEADPHONES_TWS, updated.outputProfile)
        assertEquals(1, observerCalls)
        assertEquals(updated, observed)
        assertFalse(processor.hasAppliedEffect)
    }

    @Test
    fun presetsWithoutAnAvailableOsUltraSceneLeaveSettingsAndObserversUntouched() {
        val processor = configuredProcessor(enabled = false, intensityPercent = 33f)
        processor.setOutputProfile(OsUltraOutputProfile.STEREO_SPEAKERS)
        val before = processor.snapshot()
        var observerCalls = 0
        processor.onSettingsChanged = { observerCalls += 1 }

        assertFalse(processor.applyPresetScene(EqualizerPreset.BALANCED_DAILY))
        assertFalse(processor.applyPresetScene(EqualizerPreset.CINEMA_SPATIAL))
        assertFalse(processor.applyPresetScene(EqualizerPreset.LIVE_STAGE))

        assertEquals(before, processor.snapshot())
        assertEquals(0, observerCalls)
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
