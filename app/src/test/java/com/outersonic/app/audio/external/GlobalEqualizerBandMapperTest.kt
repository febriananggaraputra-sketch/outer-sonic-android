package com.outersonic.app.audio.external

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalEqualizerBandMapperTest {
    @Test
    fun mapsExactTenBandFrequenciesAndDoesNotAddOffsetForCutsOnly() {
        val gains = listOf(-5f, -3f, -1f, 0f, 0f, -1f, -2f, -1f, -2f, -3f)
        val mapped = GlobalEqualizerBandMapper.map(
            gains, GlobalEqualizerBandMapper.targetFrequenciesHz, -1_500, 1_500
        )
        assertEquals(gains.map { (it * 100).toInt().toShort() }, mapped.levelsMillibels)
        assertEquals(0f, mapped.positiveGainOffsetDb)
    }

    @Test
    fun positivePeakIsShiftedDownSoNativeBandsDoNotBoost() {
        val gains = listOf(4f, 3f, 2f, 0f, -1f, -1f, 0f, 0f, 0f, -1f)
        val mapped = GlobalEqualizerBandMapper.map(
            gains, listOf(60, 230, 910, 3_600, 14_000), -1_500, 1_500
        )
        assertEquals(4f, mapped.positiveGainOffsetDb)
        assertTrue(mapped.levelsMillibels.all { it <= 0 })
        assertEquals(5, mapped.levelsMillibels.size)
    }

    @Test
    fun mapsToNativeBandCountAndClampsToDeviceRange() {
        val mapped = GlobalEqualizerBandMapper.map(
            List(10) { 12f }, listOf(60, 250, 1_000, 4_000, 16_000), -600, 600
        )
        assertEquals(listOf(0, 0, 0, 0, 0), mapped.levelsMillibels.map { it.toInt() })
        assertEquals(12f, mapped.positiveGainOffsetDb)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsIncorrectTenBandVector() {
        GlobalEqualizerBandMapper.map(listOf(1f, 2f), listOf(100), -1_500, 1_500)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidNativeFrequency() {
        GlobalEqualizerBandMapper.map(List(10) { 0f }, listOf(0), -1_500, 1_500)
    }
    @Test
    fun sanitizesNonFiniteGainValuesBeforeMapping() {
        val gains = List(10) { index ->
            when (index) {
                0 -> Float.NaN
                1 -> Float.POSITIVE_INFINITY
                2 -> Float.NEGATIVE_INFINITY
                else -> 0f
            }
        }
        val mapped = GlobalEqualizerBandMapper.map(
            gains, GlobalEqualizerBandMapper.targetFrequenciesHz, -1_500, 1_500
        )
        assertEquals(10, mapped.levelsMillibels.size)
        assertTrue(mapped.levelsMillibels.all { it.toInt() == 0 })
        assertEquals(0f, mapped.positiveGainOffsetDb)
    }

}
