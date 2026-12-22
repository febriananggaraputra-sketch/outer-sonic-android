package com.outersonic.app.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OversampledTruePeakMeterTest {

    @Test
    fun ebuQuarterRateSineAtZeroPhaseMeasuresMinusSixDbTp() {
        assertEbuSine(0.25, 0.0, 0.5, -6.0)
    }

    @Test
    fun ebuQuarterRateSineAtFortyFiveDegreesDetectsIntersamplePeak() {
        val samples = createFadedSine(0.25, PI / 4.0, 0.5)
        val reading = measure(samples)

        assertTrue(
            "Sample peak should under-read the quarter-rate 45-degree test tone",
            reading.samplePeakDbFs < -8.9f
        )
        assertInEbuTolerance(reading.truePeakDbTp, -6.0)
    }

    @Test
    fun ebuSixthRateAndEighthRateSinesMeetTruePeakTolerance() {
        assertEbuSine(1.0 / 6.0, PI / 3.0, 0.5, -6.0)
        assertEbuSine(1.0 / 8.0, 3.0 * PI / 8.0, 0.5, -6.0)
    }

    @Test
    fun ebuOverFullScaleQuarterRateToneReportsPositiveDbTp() {
        val samples = createFadedSine(0.25, PI / 4.0, 1.41)
        val reading = measure(samples)

        assertInEbuTolerance(reading.truePeakDbTp, 3.0)
        assertTrue("True peak above full scale must remain representable", reading.truePeak > 1f)
    }

    @Test
    fun chunkBoundariesDoNotChangeTheMeasuredPeak() {
        val frameCount = 12_345
        val channelCount = 2
        val samples = FloatArray(frameCount * channelCount) { index ->
            val frame = index / channelCount
            val phase = 2.0 * PI * 0.249 * frame
            val channelOffset = if (index % channelCount == 0) 0.21 else 1.1
            (
                channelOffset * sin(
                    phase + if (index % channelCount == 0) 0.1 else 0.7
                )
                ).toFloat()
        }

        val wholeMeter = OversampledTruePeakMeter(channelCount)
        val whole = wholeMeter.processInterleavedPcm(samples)
        val wholeTail = wholeMeter.finish()
        val wholeSamplePeak = max(whole.samplePeak, wholeTail.samplePeak)
        val wholeTruePeak = max(whole.truePeak, wholeTail.truePeak)

        val chunkedMeter = OversampledTruePeakMeter(channelCount)
        var chunkedSamplePeak = 0f
        var chunkedTruePeak = 0f
        var frameOffset = 0
        val chunkPattern = intArrayOf(1, 17, 257, 3, 64, 509)
        var patternIndex = 0
        while (frameOffset < frameCount) {
            val frames = minOf(
                chunkPattern[patternIndex % chunkPattern.size],
                frameCount - frameOffset
            )
            val reading = chunkedMeter.processInterleavedPcm(
                samples,
                offset = frameOffset * channelCount,
                length = frames * channelCount
            )
            chunkedSamplePeak = max(chunkedSamplePeak, reading.samplePeak)
            chunkedTruePeak = max(chunkedTruePeak, reading.truePeak)
            frameOffset += frames
            patternIndex++
        }
        val tail = chunkedMeter.finish()
        chunkedTruePeak = max(chunkedTruePeak, tail.truePeak)

        assertEquals(wholeSamplePeak, chunkedSamplePeak, 0.000001f)
        assertEquals(wholeTruePeak, chunkedTruePeak, 0.000001f)
    }

    @Test
    fun perFrameTruePeakOutputIsChunkInvariantAndMatchesBlockPeak() {
        val frameCount = 1_024
        val channelCount = 2
        val samples = FloatArray(frameCount * channelCount) { index ->
            val frame = index / channelCount
            val channelPhase = if (index % channelCount == 0) 0.2 else 0.8
            (0.73 * sin(2.0 * PI * 0.217 * frame + channelPhase)).toFloat()
        }

        val wholeFramePeaks = FloatArray(frameCount)
        val wholeMeter = OversampledTruePeakMeter(channelCount)
        val wholeReading = wholeMeter.processInterleavedPcm(
            samples = samples,
            frameTruePeakOutput = wholeFramePeaks
        )
        wholeMeter.finish()

        val chunkedFramePeaks = FloatArray(frameCount + 4) { -1f }
        val chunkedMeter = OversampledTruePeakMeter(channelCount)
        val chunkPattern = intArrayOf(1, 13, 2, 127, 31)
        var frameOffset = 0
        var patternIndex = 0
        var chunkedPeak = 0f
        while (frameOffset < frameCount) {
            val frames = minOf(
                chunkPattern[patternIndex % chunkPattern.size],
                frameCount - frameOffset
            )
            val reading = chunkedMeter.processInterleavedPcm(
                samples = samples,
                offset = frameOffset * channelCount,
                length = frames * channelCount,
                frameTruePeakOutput = chunkedFramePeaks,
                frameTruePeakOffset = frameOffset + 2
            )
            chunkedPeak = max(chunkedPeak, reading.truePeak)
            frameOffset += frames
            patternIndex++
        }
        chunkedMeter.finish()

        assertEquals(wholeReading.truePeak, chunkedPeak, 0.000001f)
        repeat(frameCount) { frame ->
            assertEquals(
                "Frame detector output changed at chunk boundary $frame",
                wholeFramePeaks[frame],
                chunkedFramePeaks[frame + 2],
                0.000001f
            )
        }
        assertEquals(-1f, chunkedFramePeaks[0], 0f)
        assertEquals(-1f, chunkedFramePeaks[1], 0f)
        assertEquals(-1f, chunkedFramePeaks[frameCount + 2], 0f)
        assertEquals(-1f, chunkedFramePeaks[frameCount + 3], 0f)
    }

    @Test
    fun singleStereoFramePathMatchesBlockPerFramePeakOutput() {
        val frameCount = 4_096
        val samples = FloatArray(frameCount * 2) { index ->
            val frame = index / 2
            val channelPhase = if (index % 2 == 0) 0.19 else 0.73
            val base = 0.61 * sin(2.0 * PI * 0.213 * frame + channelPhase)
            val upper = 0.17 * sin(2.0 * PI * 0.391 * frame + channelPhase * 0.7)
            (base + upper).toFloat()
        }

        val expectedFramePeaks = FloatArray(frameCount)
        val blockMeter = OversampledTruePeakMeter(channelCount = 2)
        blockMeter.processInterleavedPcm(
            samples = samples,
            frameTruePeakOutput = expectedFramePeaks
        )
        blockMeter.finish()

        val streamingMeter = OversampledTruePeakMeter(channelCount = 2)
        repeat(frameCount) { frame ->
            val actual = streamingMeter.processStereoFrame(
                samples[frame * 2],
                samples[frame * 2 + 1]
            )
            assertEquals(
                "Single-frame meter result changed at frame $frame",
                expectedFramePeaks[frame],
                actual,
                0f
            )
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun singleStereoFramePathRejectsNonStereoMeters() {
        OversampledTruePeakMeter(channelCount = 1).processStereoFrame(0.2f, -0.2f)
    }

    @Test
    fun channelsAreMeasuredIndependentlyAndHighestChannelWins() {
        val sampleRate = 48_000
        val frames = sampleRate / 10
        val interleaved = FloatArray(frames * 2)
        repeat(frames) { frame ->
            val phase = 2.0 * PI * 0.25 * frame
            interleaved[frame * 2] = (0.25 * sin(phase)).toFloat()
            interleaved[frame * 2 + 1] =
                (0.5 * sin(phase + PI / 4.0)).toFloat()
        }

        val reading = measure(interleaved, channelCount = 2)
        assertTrue(reading.truePeak > 0.49f)
        assertTrue(reading.truePeak < 0.51f)
        assertEquals(0.3535534f, reading.samplePeak, 0.0001f)
    }

    @Test
    fun finishAndResetDoNotLeakPreviousSignalIntoNextMeasurement() {
        val meter = OversampledTruePeakMeter(channelCount = 1)
        meter.processInterleavedPcm(FloatArray(512) { 0.8f })
        val tail = meter.finish()
        assertTrue(tail.truePeak > 0.8f)
        assertEquals(0f, meter.processInterleavedPcm(FloatArray(128)).truePeak, 0f)
    }

    @Test
    fun finishDrainsTheFirTailOnlyOnceAndLeavesMeterReadyForNextStream() {
        val meter = OversampledTruePeakMeter(channelCount = 1)
        meter.processInterleavedPcm(FloatArray(64) { frame ->
            if (frame == 63) 0.9f else 0f
        })

        val firstTail = meter.finish()
        val secondTail = meter.finish()

        assertTrue("The final impulse must contribute to the drained FIR tail", firstTail.truePeak > 0f)
        assertEquals("A second finish must not replay the previous stream tail", 0f, secondTail.truePeak, 0f)
        assertEquals(
            "The next stream must begin with cleared interpolation history",
            0f,
            meter.processInterleavedPcm(FloatArray(64)).truePeak,
            0f
        )
    }

    @Test
    fun compositeBandLimitedSignalsTrackHighResolutionReferenceWithinQuarterDb() {
        val cases = listOf(
            listOf(
                TestTone(1_000.0, 0.10, 0.2),
                TestTone(7_000.0, 0.12, 1.1),
                TestTone(13_000.0, 0.08, 2.7),
                TestTone(18_000.0, 0.05, 4.3)
            ),
            listOf(
                TestTone(420.0, 0.08, 1.0),
                TestTone(3_300.0, 0.09, 2.1),
                TestTone(8_900.0, 0.07, 3.4),
                TestTone(15_100.0, 0.05, 0.5),
                TestTone(20_500.0, 0.03, 4.2)
            ),
            listOf(
                TestTone(1_200.0, 0.12, 0.1),
                TestTone(5_600.0, 0.11, 1.3),
                TestTone(11_200.0, 0.07, 2.4),
                TestTone(17_700.0, 0.04, 3.1),
                TestTone(21_000.0, 0.025, 4.8)
            )
        )
        val sampleRateHz = 48_000
        val frameCount = 8_192

        cases.forEachIndexed { caseIndex, tones ->
            val samples = FloatArray(frameCount) { frame ->
                tones.sumOf { tone ->
                    tone.amplitude * sin(
                        2.0 * PI * tone.frequencyHz * frame / sampleRateHz + tone.phaseRadians
                    )
                }.toFloat()
            }
            val measured = measure(samples)
            val referencePeak = highResolutionReferencePeak(
                tones = tones,
                frameCount = frameCount,
                oversamplingFactor = 32,
                edgeMarginFrames = 16,
                sampleRateHz = sampleRateHz
            )
            val referenceDbTp = (20.0 * log10(referencePeak)).toFloat()
            val errorDb = measured.truePeakDbTp - referenceDbTp

            assertTrue(
                "Composite case $caseIndex differs from its high-resolution reference by " +
                    "$errorDb dB (meter=${measured.truePeakDbTp}, reference=$referenceDbTp)",
                abs(errorDb) <= 0.25f
            )
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSampleRatesWithoutMatchingFirCoefficients() {
        OversampledTruePeakMeter(channelCount = 2, sampleRateHz = 44_100)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroChannels() {
        OversampledTruePeakMeter(channelCount = 0)
    }

    @Test
    fun rejectsNonFiniteSamplesWithoutPoisoningMeasurementState() {
        val meter = OversampledTruePeakMeter(channelCount = 1)
        val block = meter.processInterleavedPcm(
            floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.25f)
        )
        val tail = meter.finish()

        assertEquals(0.25f, block.samplePeak, 0.000001f)
        assertTrue(block.truePeak.isFinite())
        assertTrue(max(block.truePeak, tail.truePeak) >= 0.25f)
        assertEquals(0f, meter.processInterleavedPcm(FloatArray(32)).truePeak, 0f)
    }

    @Test
    fun offsetAndLengthMeasureOnlyTheRequestedSliceWithoutMutatingSource() {
        val source = FloatArray(80) { index ->
            when (index) {
                in 0..7 -> 0.99f
                in 72..79 -> -0.99f
                else -> (0.4 * sin(2.0 * PI * 0.21 * index)).toFloat()
            }
        }
        val original = source.copyOf()
        val slice = source.copyOfRange(8, 72)

        val sliceReading = measure(slice, channelCount = 2)
        val meter = OversampledTruePeakMeter(channelCount = 2)
        val block = meter.processInterleavedPcm(source, offset = 8, length = 64)
        val tail = meter.finish()
        val sourceSliceReading = OversampledTruePeakMeter.Reading(
            block.samplePeak,
            max(block.truePeak, tail.truePeak)
        )

        assertEquals(sliceReading.samplePeak, sourceSliceReading.samplePeak, 0.000001f)
        assertEquals(sliceReading.truePeak, sourceSliceReading.truePeak, 0.000001f)
        assertTrue(original.contentEquals(source))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverflowingInputRanges() {
        OversampledTruePeakMeter(channelCount = 1)
            .processInterleavedPcm(floatArrayOf(0.1f, 0.2f), offset = 1, length = Int.MAX_VALUE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInputThatDoesNotContainWholeInterleavedFrames() {
        OversampledTruePeakMeter(channelCount = 2)
            .processInterleavedPcm(floatArrayOf(0.1f, 0.2f, 0.3f))
    }

    private data class TestTone(
        val frequencyHz: Double,
        val amplitude: Double,
        val phaseRadians: Double
    )

    private fun highResolutionReferencePeak(
        tones: List<TestTone>,
        frameCount: Int,
        oversamplingFactor: Int,
        edgeMarginFrames: Int,
        sampleRateHz: Int
    ): Double {
        var peak = 0.0
        for (frame in edgeMarginFrames until frameCount - edgeMarginFrames) {
            repeat(oversamplingFactor) { subSample ->
                val position = frame + subSample.toDouble() / oversamplingFactor
                var value = 0.0
                tones.forEach { tone ->
                    value += tone.amplitude * sin(
                        2.0 * PI * tone.frequencyHz * position / sampleRateHz +
                            tone.phaseRadians
                    )
                }
                peak = max(peak, abs(value))
            }
        }
        return peak
    }

    private fun assertEbuSine(
        normalizedFrequency: Double,
        phaseRadians: Double,
        amplitude: Double,
        expectedDbTp: Double
    ) {
        val reading = measure(createFadedSine(normalizedFrequency, phaseRadians, amplitude))
        assertInEbuTolerance(reading.truePeakDbTp, expectedDbTp)
    }

    private fun assertInEbuTolerance(measuredDbTp: Float, expectedDbTp: Double) {
        assertTrue(
            "Measured $measuredDbTp dBTP is outside EBU tolerance around $expectedDbTp dBTP",
            measuredDbTp >= expectedDbTp - 0.4 &&
                measuredDbTp <= expectedDbTp + 0.2
        )
    }

    private fun createFadedSine(
        normalizedFrequency: Double,
        phaseRadians: Double,
        amplitude: Double
    ): FloatArray {
        val sampleRate = 48_000
        val frameCount = sampleRate
        val fadeFrames = sampleRate / 100 // 10 ms.
        return FloatArray(frameCount) { frame ->
            val fadeIn = (frame.toDouble() / fadeFrames).coerceIn(0.0, 1.0)
            val fadeOut = ((frameCount - 1 - frame).toDouble() / fadeFrames)
                .coerceIn(0.0, 1.0)
            val envelope = minOf(fadeIn, fadeOut)
            (
                amplitude * sin(
                    2.0 * PI * normalizedFrequency * frame + phaseRadians
                ) * envelope
                ).toFloat()
        }
    }

    private fun measure(
        samples: FloatArray,
        channelCount: Int = 1
    ): OversampledTruePeakMeter.Reading {
        val meter = OversampledTruePeakMeter(channelCount)
        val block = meter.processInterleavedPcm(samples)
        val tail = meter.finish()
        return OversampledTruePeakMeter.Reading(
            samplePeak = block.samplePeak,
            truePeak = max(block.truePeak, tail.truePeak)
        )
    }
}
