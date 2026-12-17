package com.outersonic.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerResponseAnalyzerTest {

    @Test
    fun flatReferenceProducesUnityResponseAcrossTheAnalysisRange() {
        val report = EqualizerResponseAnalyzer.analyze(
            settings = TenBandEqualizerProcessor.Settings(
                enabled = true,
                gainsDb = EqualizerPreset.FLAT_REFERENCE.gainsDb,
                autoHeadroomEnabled = true
            ),
            sampleRateHz = SAMPLE_RATE_HZ,
            pointCount = 257
        )

        assertEquals(0.0, report.minimumGainDb, DB_TOLERANCE)
        assertEquals(0.0, report.maximumGainDb, DB_TOLERANCE)
        assertEquals(0.0, report.effectivePreampDb, DB_TOLERANCE)
        assertEquals(0.0, report.automaticHeadroomDb, DB_TOLERANCE)
        assertEquals(20.0, report.points.first().frequencyHz, 0.000001)
        assertEquals(20_000.0, report.points.last().frequencyHz, 0.000001)
    }

    @Test
    fun builtInHipHopAndKaraokeProfilesStayInsideAutomaticHeadroomMargin() {
        listOf(
            EqualizerPreset.HIP_HOP_GROOVE,
            EqualizerPreset.HIP_HOP_STUDIO_PRO,
            EqualizerPreset.KARAOKE_CLEAN,
            EqualizerPreset.KARAOKE_STUDIO_PRO
        ).forEach { preset ->
            val report = EqualizerResponseAnalyzer.analyze(
                settings = TenBandEqualizerProcessor.Settings(
                    enabled = true,
                    gainsDb = preset.gainsDb,
                    parametricFilters = preset.parametricFilters,
                    autoHeadroomEnabled = true
                ),
                sampleRateHz = SAMPLE_RATE_HZ,
                pointCount = 4_097
            )

            assertTrue("${preset.id}: expected finite minimum", report.minimumGainDb.isFinite())
            assertTrue("${preset.id}: expected finite maximum", report.maximumGainDb.isFinite())
            assertTrue("${preset.id}: automatic headroom should remain finite", report.automaticHeadroomDb.isFinite())
            assertTrue("${preset.id}: combined response should remain below the 0 dBFS linear model",
                report.maximumGainDb <= 0.10)
            assertTrue("${preset.id}: response summary must be ordered",
                report.minimumGainDb <= report.maximumGainDb)
            if (preset.gainsDb.any { it > 0f } ||
                preset.parametricFilters.any { it.enabled && it.gainDb > 0f }
            ) {
                assertTrue("${preset.id}: boosted profile should request headroom",
                    report.automaticHeadroomDb < 0.0)
            }
        }
    }

    @Test
    fun analyzerIncludesManualPreampWhenAutomaticHeadroomIsDisabled() {
        val report = EqualizerResponseAnalyzer.analyze(
            settings = TenBandEqualizerProcessor.Settings(
                enabled = true,
                preampDb = 3f,
                autoHeadroomEnabled = false
            ),
            sampleRateHz = SAMPLE_RATE_HZ,
            pointCount = 129
        )

        assertEquals(3.0, report.effectivePreampDb, DB_TOLERANCE)
        assertEquals(3.0, report.minimumGainDb, DB_TOLERANCE)
        assertEquals(3.0, report.maximumGainDb, DB_TOLERANCE)
        assertEquals(0.0, report.automaticHeadroomDb, DB_TOLERANCE)
    }

    @Test
    fun disabledProcessorReportsUnityEvenWhenStoredSettingsContainBoosts() {
        val report = EqualizerResponseAnalyzer.analyze(
            settings = TenBandEqualizerProcessor.Settings(
                enabled = false,
                gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { 12f },
                bassDb = 9f,
                trebleDb = 9f,
                vocalDb = 9f,
                preampDb = 12f,
                autoHeadroomEnabled = false,
                parametricFilters = List(ParametricEqDefaults.BAND_COUNT) {
                    ParametricEqBand(
                        enabled = true,
                        type = ParametricFilterType.PEAK,
                        frequencyHz = 1_000f,
                        q = 1f,
                        gainDb = 12f
                    )
                }
            ),
            sampleRateHz = SAMPLE_RATE_HZ,
            pointCount = 65
        )

        assertEquals(0.0, report.minimumGainDb, DB_TOLERANCE)
        assertEquals(0.0, report.maximumGainDb, DB_TOLERANCE)
        assertEquals(0.0, report.effectivePreampDb, DB_TOLERANCE)
        assertEquals(0.0, report.automaticHeadroomDb, DB_TOLERANCE)
    }

    @Test
    fun nonFiniteSettingsAreSanitizedBeforeResponseAnalysis() {
        val report = EqualizerResponseAnalyzer.analyze(
            settings = TenBandEqualizerProcessor.Settings(
                enabled = true,
                gainsDb = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY),
                bassDb = Float.NaN,
                trebleDb = Float.POSITIVE_INFINITY,
                vocalDb = Float.NEGATIVE_INFINITY,
                preampDb = Float.NaN,
                autoHeadroomEnabled = true,
                parametricFilters = listOf(
                    ParametricEqBand(
                        enabled = true,
                        frequencyHz = Float.NaN,
                        q = Float.NaN,
                        gainDb = Float.NaN
                    )
                )
            ),
            sampleRateHz = SAMPLE_RATE_HZ,
            pointCount = 257
        )

        assertTrue(report.points.all { it.frequencyHz.isFinite() && it.gainDb.isFinite() })
        assertEquals(0.0, report.minimumGainDb, DB_TOLERANCE)
        assertEquals(0.0, report.maximumGainDb, DB_TOLERANCE)
    }

    @Test
    fun responseGridIsLogarithmicAndCsvHasOneRowPerPoint() {
        val report = EqualizerResponseAnalyzer.analyze(
            settings = TenBandEqualizerProcessor.Settings(),
            sampleRateHz = SAMPLE_RATE_HZ,
            pointCount = 257
        )

        val ratios = report.points.zipWithNext { left, right ->
            right.frequencyHz / left.frequencyHz
        }
        val expectedRatio = ratios.first()
        assertTrue(ratios.all { kotlin.math.abs(it - expectedRatio) < 0.0000001 })

        val rows = report.toCsv().trimEnd('\n').lineSequence().toList()
        assertEquals(report.points.size + 1, rows.size)
        assertEquals("frequency_hz,gain_db", rows.first())
        assertTrue(rows.drop(1).all { it.split(',').size == 2 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidPointCounts() {
        EqualizerResponseAnalyzer.analyze(
            settings = TenBandEqualizerProcessor.Settings(),
            sampleRateHz = SAMPLE_RATE_HZ,
            pointCount = 1
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSampleRatesOutsideTheSupportedAnalysisRange() {
        EqualizerResponseAnalyzer.analyze(
            settings = TenBandEqualizerProcessor.Settings(),
            sampleRateHz = 40,
            pointCount = 32
        )
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 48_000
        const val DB_TOLERANCE = 0.0001
    }
}
