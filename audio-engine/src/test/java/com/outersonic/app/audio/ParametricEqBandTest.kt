package com.outersonic.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParametricEqBandTest {
    @Test
    fun peakBandClampsFrequencyQAndGain() {
        val safe = ParametricEqBand(
            enabled = true,
            type = ParametricFilterType.PEAK,
            frequencyHz = Float.POSITIVE_INFINITY,
            q = 50f,
            gainDb = -30f
        ).sanitized()
        assertEquals(ParametricEqBand.DEFAULT_FREQUENCY_HZ, safe.frequencyHz)
        assertEquals(ParametricEqBand.MAX_PEAK_Q, safe.q)
        assertEquals(ParametricEqBand.MIN_GAIN_DB, safe.gainDb)
    }

    @Test
    fun shelfSlopeUsesItsOwnSafeRange() {
        val safe = ParametricEqBand(
            type = ParametricFilterType.HIGH_SHELF,
            frequencyHz = 18_000f,
            q = 8f,
            gainDb = 8f
        ).sanitized()
        assertEquals(ParametricEqBand.MAX_SHELF_SLOPE, safe.q)
        assertEquals(18_000f, safe.frequencyHz)
        assertEquals(8f, safe.gainDb)
    }

    @Test
    fun nonFiniteParametersFallBackToNeutralSafeDefaults() {
        val safe = ParametricEqBand(
            frequencyHz = Float.NaN,
            q = Float.NaN,
            gainDb = Float.NaN
        ).sanitized()
        assertEquals(ParametricEqBand.DEFAULT_FREQUENCY_HZ, safe.frequencyHz)
        assertEquals(ParametricEqBand.DEFAULT_Q, safe.q)
        assertEquals(0f, safe.gainDb)
        assertTrue(safe.frequencyHz.isFinite() && safe.q.isFinite() && safe.gainDb.isFinite())
    }

    @Test
    fun createsFiveNeutralDefaultBands() {
        val defaults = ParametricEqDefaults.create()
        assertEquals(ParametricEqDefaults.BAND_COUNT, defaults.size)
        assertTrue(defaults.all { !it.enabled && it.gainDb == 0f })
    }
}
