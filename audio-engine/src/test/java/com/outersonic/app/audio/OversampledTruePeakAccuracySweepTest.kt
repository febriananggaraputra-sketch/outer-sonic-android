package com.outersonic.app.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Research-only characterization of the current Annex 2 4x FIR and two
 * windowed-sinc oversampling candidates. Candidate filters are not production
 * code and are not connected to the playback chain.
 */
class OversampledTruePeakAccuracySweepTest {

    @Test
    fun frequencyAndPhaseSweepComparesFourThroughSixtyFourTimesInterpolators() {
        val frequencies = frequencyGrid()
        val startPhases = (0 until PHASE_SWEEP_COUNT).map { phaseIndex ->
            2.0 * PI * phaseIndex / PHASE_SWEEP_COUNT
        }

        val fourTimes = evaluateCurrentFourPhaseMeter(frequencies, startPhases)
        val eightTimes = evaluateWindowedSincCandidate(
            frequencies = frequencies,
            startPhases = startPhases,
            oversamplingFactor = 8,
            tapCount = CANDIDATE_TAP_COUNT
        )
        val sixteenTimes = evaluateWindowedSincCandidate(
            frequencies = frequencies,
            startPhases = startPhases,
            oversamplingFactor = 16,
            tapCount = CANDIDATE_TAP_COUNT
        )

        val thirtyTwoTimes = evaluateWindowedSincCandidate(
            frequencies = frequencies,
            startPhases = startPhases,
            oversamplingFactor = 32,
            tapCount = 64
        )
        val sixtyFourTimes = evaluateWindowedSincCandidate(
            frequencies = frequencies,
            startPhases = startPhases,
            oversamplingFactor = 64,
            tapCount = 96
        )

        // The current 4x Annex 2 FIR is characterized, not certified, by this
        // synthetic sweep. Keep the observed envelope broad enough for
        // platform-independent Float arithmetic while still catching drift.
        assertTrue("4x lower error bound was " + fourTimes.minErrorDb, fourTimes.minErrorDb >= -0.31)
        assertTrue("4x upper error bound was " + fourTimes.maxErrorDb, fourTimes.maxErrorDb <= 0.23)
        // The former 1% amplitude reserve (~0.087 dB) was narrower than the
        // characterized 4x under-read envelope. Keep that historical mismatch visible;
        // the newer 0.89 stress-fixture guard is still provisional, not a qualification.
        val onePercentGuardDb = 20.0 * log10(0.99)
        assertTrue(
            "The 1% guard ($onePercentGuardDb dB) is narrower than the characterized " +
                "4x under-read (${fourTimes.minErrorDb} dB)",
            fourTimes.minErrorDb < onePercentGuardDb
        )

        // 8x and 16x use test-only 32-tap Blackman-windowed sinc prototypes.
        // They are accuracy candidates, not standardized/production filters.
        assertTrue("8x lower error bound was " + eightTimes.minErrorDb, eightTimes.minErrorDb >= -0.12)
        assertTrue("8x upper error bound was " + eightTimes.maxErrorDb, eightTimes.maxErrorDb <= 0.01)
        assertTrue("16x lower error bound was " + sixteenTimes.minErrorDb, sixteenTimes.minErrorDb >= -0.06)
        assertTrue("16x upper error bound was " + sixteenTimes.maxErrorDb, sixteenTimes.maxErrorDb <= 0.01)

        // Higher-resolution test-only Blackman-windowed sinc candidates provide
        // a convergence check for the 16x/32-tap estimate used in other tests.
        // These remain numerical references, not standardized true-peak meters.
        assertTrue("32x/64-tap lower error bound was " + thirtyTwoTimes.minErrorDb,
            thirtyTwoTimes.minErrorDb >= -0.01)
        assertTrue("32x/64-tap upper error bound was " + thirtyTwoTimes.maxErrorDb,
            thirtyTwoTimes.maxErrorDb <= 0.005)
        assertTrue("64x/96-tap lower error bound was " + sixtyFourTimes.minErrorDb,
            sixtyFourTimes.minErrorDb >= -0.003)
        assertTrue("64x/96-tap upper error bound was " + sixtyFourTimes.maxErrorDb,
            sixtyFourTimes.maxErrorDb <= 0.001)

        assertTrue(
            "32x/64-tap candidate should improve on the 16x/32-tap candidate",
            thirtyTwoTimes.maxAbsoluteErrorDb < sixteenTimes.maxAbsoluteErrorDb * 0.2
        )
        assertTrue(
            "64x/96-tap candidate should improve on the 32x/64-tap candidate",
            sixtyFourTimes.maxAbsoluteErrorDb < thirtyTwoTimes.maxAbsoluteErrorDb * 0.5
        )

        System.out.println(
            "TRUE_PEAK_INTERPOLATOR_ACCURACY " +
                "4x=${fourTimes.minErrorDb}..${fourTimes.maxErrorDb}dB " +
                "8x=${eightTimes.minErrorDb}..${eightTimes.maxErrorDb}dB " +
                "16x32=${sixteenTimes.minErrorDb}..${sixteenTimes.maxErrorDb}dB " +
                "32x64=${thirtyTwoTimes.minErrorDb}..${thirtyTwoTimes.maxErrorDb}dB " +
                "64x96=${sixtyFourTimes.minErrorDb}..${sixtyFourTimes.maxErrorDb}dB"
        )

        assertTrue(
            "8x candidate should reduce the 4x worst absolute error",
            eightTimes.maxAbsoluteErrorDb < fourTimes.maxAbsoluteErrorDb * 0.5
        )
        assertTrue(
            "16x candidate should improve on the 8x candidate",
            sixteenTimes.maxAbsoluteErrorDb < eightTimes.maxAbsoluteErrorDb * 0.6
        )
    }

    private fun evaluateCurrentFourPhaseMeter(
        frequencies: List<Double>,
        startPhases: List<Double>
    ): SweepBounds {
        var minimumErrorDb = Double.POSITIVE_INFINITY
        var maximumErrorDb = Double.NEGATIVE_INFINITY
        val referenceDbTp = 20.0 * log10(TEST_AMPLITUDE.toDouble())

        frequencies.forEach { normalizedFrequency ->
            val angularFrequency = 2.0 * PI * normalizedFrequency
            startPhases.forEach { startPhase ->
                val meter = OversampledTruePeakMeter(channelCount = 1)
                val warmup = FloatArray(WARMUP_FRAMES) { frame ->
                    (TEST_AMPLITUDE * sin(angularFrequency * frame + startPhase)).toFloat()
                }
                meter.processInterleavedPcm(warmup)

                val signal = FloatArray(SWEEP_FRAMES) { frame ->
                    val absoluteFrame = WARMUP_FRAMES + frame
                    (TEST_AMPLITUDE * sin(angularFrequency * absoluteFrame + startPhase)).toFloat()
                }
                val reading = meter.processInterleavedPcm(signal)
                val errorDb = reading.truePeakDbTp.toDouble() - referenceDbTp
                minimumErrorDb = minOf(minimumErrorDb, errorDb)
                maximumErrorDb = maxOf(maximumErrorDb, errorDb)
            }
        }

        return SweepBounds(minimumErrorDb, maximumErrorDb)
    }

    /**
     * Evaluates each candidate FIR's exact sinusoidal frequency response, then
     * sweeps discrete frame positions and start phases. This avoids turning a
     * test-only accuracy study into a slow per-sample 16x software benchmark.
     */
    private fun evaluateWindowedSincCandidate(
        frequencies: List<Double>,
        startPhases: List<Double>,
        oversamplingFactor: Int,
        tapCount: Int
    ): SweepBounds {
        val filters = createBlackmanWindowedSincFilters(oversamplingFactor, tapCount)
        val integerDelay = tapCount / 2
        var minimumErrorDb = Double.POSITIVE_INFINITY
        var maximumErrorDb = Double.NEGATIVE_INFINITY

        frequencies.forEach { normalizedFrequency ->
            val angularFrequency = 2.0 * PI * normalizedFrequency
            val sineAtFrame = DoubleArray(SWEEP_FRAMES) { frame ->
                sin(angularFrequency * (WARMUP_FRAMES + frame))
            }
            val cosineAtFrame = DoubleArray(SWEEP_FRAMES) { frame ->
                cos(angularFrequency * (WARMUP_FRAMES + frame))
            }
            val sineAtDelayedSample = DoubleArray(SWEEP_FRAMES) { frame ->
                sin(angularFrequency * (WARMUP_FRAMES + frame - integerDelay))
            }
            val cosineAtDelayedSample = DoubleArray(SWEEP_FRAMES) { frame ->
                cos(angularFrequency * (WARMUP_FRAMES + frame - integerDelay))
            }

            // A filter output is A * (real * sin(theta) + imaginary * cos(theta)).
            // The time offset matches the candidate's causal, (tapCount - 1)-delayed history.
            val responses = filters.map { coefficients ->
                var real = 0.0
                var imaginary = 0.0
                coefficients.forEachIndexed { tap, coefficient ->
                    val offset = tap - (tapCount - 1)
                    val angle = angularFrequency * offset
                    real += coefficient * cos(angle)
                    imaginary += coefficient * sin(angle)
                }
                real to imaginary
            }

            startPhases.forEach { startPhase ->
                val phaseCosine = cos(startPhase)
                val phaseSine = sin(startPhase)
                var peak = 0.0

                // Preserve the delayed direct-sample path used by a peak meter.
                for (frame in 0 until SWEEP_FRAMES) {
                    val sample = TEST_AMPLITUDE * (
                        sineAtDelayedSample[frame] * phaseCosine +
                            cosineAtDelayedSample[frame] * phaseSine
                        )
                    peak = maxOf(peak, abs(sample))
                }

                responses.forEach { (real, imaginary) ->
                    val sineCoefficient = real * phaseCosine - imaginary * phaseSine
                    val cosineCoefficient = real * phaseSine + imaginary * phaseCosine
                    for (frame in 0 until SWEEP_FRAMES) {
                        val output = TEST_AMPLITUDE * (
                            sineAtFrame[frame] * sineCoefficient +
                                cosineAtFrame[frame] * cosineCoefficient
                            )
                        peak = maxOf(peak, abs(output))
                    }
                }

                val errorDb = 20.0 * log10(peak / TEST_AMPLITUDE)
                minimumErrorDb = minOf(minimumErrorDb, errorDb)
                maximumErrorDb = maxOf(maximumErrorDb, errorDb)
            }
        }

        return SweepBounds(minimumErrorDb, maximumErrorDb)
    }

    private fun createBlackmanWindowedSincFilters(
        phaseCount: Int,
        tapCount: Int
    ): Array<DoubleArray> = Array(phaseCount) { phaseIndex ->
        val center = (tapCount - 1) / 2.0 +
            (phaseIndex + 0.5) / phaseCount -
            0.5
        val coefficients = DoubleArray(tapCount) { tap ->
            val distance = tap - center
            val sinc = if (abs(distance) < 1.0e-12) {
                1.0
            } else {
                sin(PI * distance) / (PI * distance)
            }
            val windowPosition = tap.toDouble() / (tapCount - 1)
            val window = 0.42 -
                0.5 * cos(2.0 * PI * windowPosition) +
                0.08 * cos(4.0 * PI * windowPosition)
            sinc * window
        }
        val normalization = coefficients.sum()
        for (tap in coefficients.indices) {
            coefficients[tap] /= normalization
        }
        coefficients
    }

    private fun frequencyGrid(): List<Double> =
        (
            (1..45).map { it / 100.0 } +
                listOf(1.0 / 8.0, 1.0 / 6.0, 0.25, 5.0 / 12.0)
            ).distinct().sorted()

    private data class SweepBounds(
        val minErrorDb: Double,
        val maxErrorDb: Double
    ) {
        val maxAbsoluteErrorDb: Double
            get() = maxOf(abs(minErrorDb), abs(maxErrorDb))
    }

    private companion object {
        const val TEST_AMPLITUDE = 0.8f
        const val WARMUP_FRAMES = 64
        const val SWEEP_FRAMES = 2_048
        const val PHASE_SWEEP_COUNT = 8
        const val CANDIDATE_TAP_COUNT = 32
    }
}
