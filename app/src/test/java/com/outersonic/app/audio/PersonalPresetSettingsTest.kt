package com.outersonic.app.audio

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class PersonalPresetSettingsTest {
    @Test
    fun personalPresetSettingsClampUnsafeValues() {
        val settings = PersonalPresetSettings(
            enabled = true,
            gainsDb = listOf(Float.NaN, 20f, -20f) + List(7) { 0f },
            bassDb = Float.POSITIVE_INFINITY,
            trebleDb = -20f,
            vocalDb = 4f,
            preampDb = Float.NaN,
            autoHeadroomEnabled = true,
            parametricFilters = listOf(
                ParametricEqBand(
                    enabled = true,
                    type = ParametricFilterType.PEAK,
                    frequencyHz = Float.NaN,
                    q = 20f,
                    gainDb = Float.POSITIVE_INFINITY
                )
            )
        ).sanitized()

        assertEquals(0f, settings.gainsDb[0])
        assertEquals(TenBandEqualizerProcessor.MAX_GAIN_DB, settings.gainsDb[1])
        assertEquals(TenBandEqualizerProcessor.MIN_GAIN_DB, settings.gainsDb[2])
        assertEquals(0f, settings.bassDb)
        assertEquals(TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB, settings.trebleDb)
        assertEquals(4f, settings.vocalDb)
        assertEquals(0f, settings.preampDb)
        assertEquals(ParametricEqBand.DEFAULT_FREQUENCY_HZ, settings.parametricFilters[0].frequencyHz)
        assertEquals(ParametricEqBand.MAX_PEAK_Q, settings.parametricFilters[0].q)
        assertEquals(0f, settings.parametricFilters[0].gainDb)
    }

    @Test
    fun personalPresetSettingsRoundTripToProcessorSnapshot() {
        val original = TenBandEqualizerProcessor.Settings(
            enabled = false,
            gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { index -> index.toFloat() - 4f },
            bassDb = 2f,
            trebleDb = -1f,
            vocalDb = 3f,
            preampDb = -5f,
            autoHeadroomEnabled = false,
            parametricFilters = ParametricEqDefaults.create().toMutableList().also {
                it[2] = ParametricEqBand(
                    enabled = true,
                    type = ParametricFilterType.HIGH_SHELF,
                    frequencyHz = 7_500f,
                    q = 0.8f,
                    gainDb = 4f
                )
            }
        )
        val restored = PersonalPresetSettings.from(original).toProcessorSettings()

        assertEquals(original.enabled, restored.enabled)
        assertEquals(original.gainsDb, restored.gainsDb)
        assertEquals(original.bassDb, restored.bassDb)
        assertEquals(original.trebleDb, restored.trebleDb)
        assertEquals(original.vocalDb, restored.vocalDb)
        assertEquals(original.preampDb, restored.preampDb)
        assertEquals(original.autoHeadroomEnabled, restored.autoHeadroomEnabled)
        assertEquals(original.parametricFilters, restored.parametricFilters)
        assertTrue(restored.gainsDb.all { it.isFinite() })
    }
}
