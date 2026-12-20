package com.outersonic.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TruePeakLimiterPrototypeTest {

    private data class Tone(
        val frequencyHz: Double,
        val amplitude: Double,
        val phaseRadians: Double
    )

    private data class Fixture(
        val name: String,
        val mid: List<Tone>,
        val side: List<Tone>
    )

    @Test
    fun lookAheadPrototypeControlsCompositeOsUltraTruePeakAcrossFiveFixtures() {
        val limiter = TruePeakLimiterPrototype()
        val fixtures = compositeFixtures()

        fixtures.forEach { fixture ->
            val source = renderOsUltra(fixture)
            val sourceCopy = source.copyOf()
            val result = limiter.processInterleavedPcm(source)

            assertTrue(
                "${fixture.name}: fixture must exercise actual gain reduction",
                result.maximumGainReductionDb >= 0f
            )
            assertTrue(
                "${fixture.name}: output true peak exceeded the prototype ceiling: " +
                    result.outputTruePeak,
                result.outputTruePeak <= limiter.truePeakCeiling + 0.001f
            )
            assertTrue(
                "${fixture.name}: output sample peak exceeded the prototype ceiling: " +
                    result.outputSamplePeak,
                result.outputSamplePeak <= limiter.truePeakCeiling + 0.001f
            )
            assertTrue(
                "${fixture.name}: gain reduction exceeded the two-dB prototype budget: " +
                    result.maximumGainReductionDb,
                result.maximumGainReductionDb <= 2f
            )
            assertTrue(
                "${fixture.name}: the prototype must not claim less output peak than its input",
                result.inputTruePeak > 0f && result.outputTruePeak <= result.inputTruePeak
            )
            assertEquals(
                "The eight-frame look-ahead is part of the experimental latency budget",
                8,
                result.lookAheadFrames
            )
            assertTrue("The caller's source buffer must remain unchanged", source.contentEquals(sourceCopy))

            val quantizedOutput = quantizePcm16(result.outputSamples)
            val quantizedReading = measureTruePeak(quantizedOutput)
            assertTrue(
                "${fixture.name}: PCM16 re-quantization exceeded the true-peak ceiling: " +
                    quantizedReading.truePeak,
                quantizedReading.truePeak <= limiter.truePeakCeiling + 0.0015f
            )
        }
    }

    @Test
    fun belowCeilingSignalRemainsBitExactAndDoesNotTriggerGainReduction() {
        val samples = FloatArray(4_800 * 2) { index ->
            val frame = index / 2
            (0.2 * sin(2.0 * PI * 997.0 * frame / 48_000.0 + if (index % 2 == 0) 0.2 else 0.4))
                .toFloat()
        }
        val result = TruePeakLimiterPrototype().processInterleavedPcm(samples)

        assertArrayEquals(samples, result.outputSamples, 0f)
        assertEquals(0f, result.maximumGainReductionDb, 0f)
        assertTrue(result.outputTruePeak < TruePeakLimiterPrototype.DEFAULT_TRUE_PEAK_CEILING)
    }

    @Test
    fun monoSignalKeepsLeftAndRightIdenticalWhileLinkedGainReducesPeak() {
        val frames = 4_800
        val samples = FloatArray(frames * 2)
        repeat(frames) { frame ->
            val sample = (0.99 * sin(2.0 * PI * 0.25 * frame + PI / 4.0)).toFloat()
            samples[frame * 2] = sample
            samples[frame * 2 + 1] = sample
        }

        val result = TruePeakLimiterPrototype().processInterleavedPcm(samples)
        var channelDifference = 0f
        var appliedFrames = 0
        repeat(frames) { frame ->
            val left = result.outputSamples[frame * 2]
            val right = result.outputSamples[frame * 2 + 1]
            channelDifference = max(channelDifference, abs(left - right))
            if (abs(samples[frame * 2]) > 0.1f) {
                val gainLeft = left / samples[frame * 2]
                val gainRight = right / samples[frame * 2 + 1]
                assertEquals(gainLeft, gainRight, 0.000001f)
                appliedFrames++
            }
        }

        assertTrue(appliedFrames > frames / 2)
        assertEquals(0f, channelDifference, 0f)
        assertTrue(result.maximumGainReductionDb > 0f)
        assertTrue(result.outputTruePeak <= TruePeakLimiterPrototype.DEFAULT_TRUE_PEAK_CEILING + 0.001f)
    }

    @Test
    fun rejectsInvalidCeilingsAndReleaseTimes() {
        assertIllegalArgument { TruePeakLimiterPrototype(truePeakCeiling = 0f) }
        assertIllegalArgument { TruePeakLimiterPrototype(truePeakCeiling = 1f) }
        assertIllegalArgument { TruePeakLimiterPrototype(releaseMs = 0f) }
        assertIllegalArgument { TruePeakLimiterPrototype(releaseMs = Float.NaN) }
    }

    @Test
    fun rejectsInvalidOrMisalignedInputSlices() {
        val limiter = TruePeakLimiterPrototype()
        assertIllegalArgument {
            limiter.processInterleavedPcm(floatArrayOf(0.1f, 0.2f), offset = 1, length = 2)
        }
        assertIllegalArgument {
            limiter.processInterleavedPcm(floatArrayOf(0.1f, 0.2f), offset = 0, length = 1)
        }
    }

    private fun compositeFixtures(): List<Fixture> = listOf(
        Fixture(
            "mid low + side multitone",
            listOf(Tone(440.0, 0.18, 0.1), Tone(1_200.0, 0.10, 1.3)),
            listOf(Tone(997.0, 0.55, 0.4), Tone(5_000.0, 0.20, 2.0), Tone(11_000.0, 0.08, 0.9))
        ),
        Fixture(
            "wide high-frequency",
            listOf(Tone(300.0, 0.12, 0.8), Tone(2_500.0, 0.18, 0.4)),
            listOf(Tone(3_500.0, 0.42, 0.9), Tone(9_000.0, 0.28, 2.1), Tone(15_000.0, 0.08, 1.7))
        ),
        Fixture(
            "mid-heavy near headroom",
            listOf(Tone(120.0, 0.38, 0.2), Tone(1_600.0, 0.25, 1.2)),
            listOf(Tone(700.0, 0.30, 0.7), Tone(5_000.0, 0.20, 1.0))
        ),
        Fixture(
            "high side near headroom",
            listOf(Tone(1_000.0, 0.10, 0.6)),
            listOf(Tone(440.0, 0.55, 0.1), Tone(5_000.0, 0.22, 1.7), Tone(12_000.0, 0.08, 2.3))
        ),
        Fixture(
            "dense mixed",
            listOf(Tone(260.0, 0.17, 0.1), Tone(900.0, 0.14, 2.4), Tone(4_000.0, 0.08, 0.7)),
            listOf(Tone(600.0, 0.28, 1.8), Tone(3_200.0, 0.27, 0.3), Tone(8_100.0, 0.18, 2.0), Tone(14_500.0, 0.07, 0.8))
        )
    )

    private fun renderOsUltra(fixture: Fixture): FloatArray {
        val sampleRate = 48_000
        val frameCount = sampleRate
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

        val processor = OsVirtualSurroundProcessor()
        processor.setEnabled(true)
        processor.setIntensityPercent(100f)
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        val samples = FloatArray(frameCount * 2)
        repeat(frameCount * 2) { index ->
            samples[index] = output.short.toFloat() / 32768f
        }
        return samples
    }

    private fun quantizePcm16(samples: FloatArray): FloatArray =
        FloatArray(samples.size) { index ->
            val value = (samples[index] * 32768f).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            value / 32768f
        }

    private fun measureTruePeak(samples: FloatArray): OversampledTruePeakMeter.Reading {
        val padded = FloatArray(samples.size + OversampledTruePeakMeter.TAP_COUNT * 2)
        samples.copyInto(padded, endIndex = samples.size)
        val meter = OversampledTruePeakMeter(channelCount = 2)
        val block = meter.processInterleavedPcm(padded)
        val tail = meter.finish()
        return OversampledTruePeakMeter.Reading(
            samplePeak = block.samplePeak,
            truePeak = max(block.truePeak, tail.truePeak)
        )
    }

    private fun assertIllegalArgument(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
