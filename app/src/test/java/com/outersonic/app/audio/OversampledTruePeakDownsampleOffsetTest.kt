package com.outersonic.app.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Independent synthetic transient characterization inspired by the structure
 * of EBU Tech 3341:2023 true-peak cases 20-23.
 *
 * This is not an official EBU test signal or a compliance test. It creates a
 * local 4x-rate composite, applies a local anti-alias filter, and checks that
 * changing the 4x decimation phase does not cause a large true-peak error.
 */
class OversampledTruePeakDownsampleOffsetTest {

    @Test
    fun fourDownsampleOffsetsTrackIndependentReferenceWithoutRescalingInput() {
        val highRateSignal = createHighRateComposite()
        val filtered = lowPassForBaseRateDecimation(highRateSignal)
        val referencePeak = highResolutionPeak(filtered)
        assertTrue(
            "The synthetic reference peak must be finite and non-zero",
            referencePeak.isFinite() && referencePeak > 0.0
        )
        val referenceDbTp = (20.0 * log10(referencePeak)).toFloat()
        assertTrue(
            "The fixed synthetic fixture should remain close to its +3 dBTP reference: $referenceDbTp",
            referenceDbTp in 2.8f..3.2f
        )

        val unscaled = FloatArray(filtered.size) { filtered[it].toFloat() }
        val measuredSamplePeakDbFs = mutableListOf<Float>()

        for (offset in 0 until DECIMATION_FACTOR) {
            val decimated = decimateStereo(unscaled, offset)
            val meter = OversampledTruePeakMeter(channelCount = 2)
            val block = meter.processInterleavedPcm(decimated)
            val tail = meter.finish()
            val truePeak = maxOf(block.truePeak, tail.truePeak)
            val truePeakDbTp = (20.0 * log10(truePeak.toDouble())).toFloat()
            val errorDb = truePeakDbTp - referenceDbTp

            measuredSamplePeakDbFs += block.samplePeakDbFs

            assertTrue(
                "4x downsample offset $offset differs from the 32x local reference by " +
                    "$errorDb dB (meter=$truePeakDbTp, reference=$referenceDbTp)",
                errorDb >= -0.25f && errorDb <= 0.25f
            )
        }

        val samplePeakSpreadDb =
            measuredSamplePeakDbFs.maxOrNull()!! - measuredSamplePeakDbFs.minOrNull()!!
        assertTrue(
            "The fixture should expose phase-dependent sample-peak readings, got " +
                measuredSamplePeakDbFs,
            samplePeakSpreadDb > 0.8f
        )
    }

    /**
     * 4*fs waveform: a 0.50-FS fs/6 sine containing one complete, phase-
     * continuous fs/4 sine period at 1.00 amplitude. The burst begins and ends
     * at zero crossings. A short file-edge taper avoids unrelated edge clicks.
     */
    private fun createHighRateComposite(): DoubleArray {
        val samples = DoubleArray(HIGH_RATE_FRAME_COUNT)
        val burstEnd = BURST_START + HIGH_RATE_BURST_FRAMES
        for (frame in samples.indices) {
            val baseTone = 0.5 * sin(2.0 * PI * frame / 24.0)
            val burst = if (frame in BURST_START until burstEnd) {
                sin(2.0 * PI * (frame - BURST_START) / 16.0)
            } else {
                0.0
            }
            val fade = when {
                frame < EDGE_FADE_FRAMES -> {
                    val progress = frame.toDouble() / (EDGE_FADE_FRAMES - 1)
                    val gain = sin(progress * PI / 2.0)
                    gain * gain
                }
                frame >= HIGH_RATE_FRAME_COUNT - EDGE_FADE_FRAMES -> {
                    val progress = (HIGH_RATE_FRAME_COUNT - 1 - frame).toDouble() /
                        (EDGE_FADE_FRAMES - 1)
                    val gain = sin(progress * PI / 2.0)
                    gain * gain
                }
                else -> 1.0
            }
            samples[frame] = (baseTone + burst) * fade
        }
        return samples
    }

    /** Blackman-windowed sinc low-pass with cutoff at the 48 kHz Nyquist. */
    private fun lowPassForBaseRateDecimation(input: DoubleArray): DoubleArray {
        val coefficients = DoubleArray(LOW_PASS_TAP_COUNT)
        val center = (LOW_PASS_TAP_COUNT - 1) / 2.0
        for (tap in coefficients.indices) {
            val distance = tap - center
            val ideal = 2.0 * LOW_PASS_CUTOFF * sinc(2.0 * LOW_PASS_CUTOFF * distance)
            val position = tap.toDouble() / (LOW_PASS_TAP_COUNT - 1)
            val window = 0.42 -
                0.5 * kotlin.math.cos(2.0 * PI * position) +
                0.08 * kotlin.math.cos(4.0 * PI * position)
            coefficients[tap] = ideal * window
        }
        val coefficientSum = coefficients.sum()
        for (tap in coefficients.indices) coefficients[tap] /= coefficientSum

        return DoubleArray(input.size) { frame ->
            var output = 0.0
            for (tap in coefficients.indices) {
                val sourceIndex = frame + tap - center.toInt()
                if (sourceIndex in input.indices) {
                    output += input[sourceIndex] * coefficients[tap]
                }
            }
            output
        }
    }

    /**
     * 32x windowed-sinc reference interpolation of the already filtered 192 kHz
     * waveform. This is a local numerical reference, not an EBU-supplied value.
     */
    private fun highResolutionPeak(input: DoubleArray): Double {
        val coefficients = Array(REFERENCE_PHASE_COUNT) { phase ->
            val fractionalOffset = phase.toDouble() / REFERENCE_PHASE_COUNT
            DoubleArray(REFERENCE_TAP_COUNT) { tap ->
                val centeredTap = tap - REFERENCE_RADIUS
                val distance = fractionalOffset - centeredTap
                val position = tap.toDouble() / (REFERENCE_TAP_COUNT - 1)
                val window = 0.42 -
                    0.5 * kotlin.math.cos(2.0 * PI * position) +
                    0.08 * kotlin.math.cos(4.0 * PI * position)
                sinc(distance) * window
            }.also { phaseCoefficients ->
                val sum = phaseCoefficients.sum()
                for (index in phaseCoefficients.indices) phaseCoefficients[index] /= sum
            }
        }

        var peak = 0.0
        for (frame in REFERENCE_RADIUS until input.size - REFERENCE_RADIUS) {
            for (phase in 0 until REFERENCE_PHASE_COUNT) {
                var value = 0.0
                val phaseCoefficients = coefficients[phase]
                for (tap in phaseCoefficients.indices) {
                    value += input[frame + tap - REFERENCE_RADIUS] * phaseCoefficients[tap]
                }
                peak = maxOf(peak, abs(value))
            }
        }
        return peak
    }

    private fun decimateStereo(input: FloatArray, offset: Int): FloatArray {
        val frameCount = (input.size - offset + DECIMATION_FACTOR - 1) / DECIMATION_FACTOR
        return FloatArray(frameCount * 2) { index ->
            val frame = index / 2
            input[offset + frame * DECIMATION_FACTOR]
        }
    }

    private fun sinc(value: Double): Double =
        if (abs(value) < 1.0e-12) 1.0 else sin(PI * value) / (PI * value)

    private companion object {
        const val DECIMATION_FACTOR = 4
        const val HIGH_RATE_FRAME_COUNT = 4_096
        const val BURST_START = 2_048
        const val HIGH_RATE_BURST_FRAMES = 16
        const val EDGE_FADE_FRAMES = 32
        const val LOW_PASS_TAP_COUNT = 33
        const val LOW_PASS_CUTOFF = 0.125
        const val REFERENCE_TAP_COUNT = 65
        const val REFERENCE_RADIUS = REFERENCE_TAP_COUNT / 2
        const val REFERENCE_PHASE_COUNT = 32
    }
}
