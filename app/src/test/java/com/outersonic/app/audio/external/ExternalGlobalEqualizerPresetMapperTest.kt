package com.outersonic.app.audio.external

import androidx.media3.common.util.UnstableApi
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.ParametricEqBand
import com.outersonic.app.audio.ParametricEqDefaults
import com.outersonic.app.audio.ParametricFilterType
import com.outersonic.app.audio.TenBandEqualizerProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class ExternalGlobalEqualizerPresetMapperTest {
    private val nativeCenters = listOf(60, 230, 910, 3_600, 14_000)

    @Test
    fun hipHopStudioProProducesFiveSafeNativeBands() {
        val mapped = ExternalGlobalEqualizerPresetMapper.mapPreset(
            preset = EqualizerPreset.HIP_HOP_STUDIO_PRO,
            centerFrequenciesHz = nativeCenters,
            minimumLevelMillibels = -1_500,
            maximumLevelMillibels = 1_500
        )
        assertEquals(5, mapped.levelsMillibels.size)
        assertTrue(mapped.levelsMillibels.any { it.toInt() != 0 })
        assertTrue(mapped.levelsMillibels.all { it.toInt() <= 0 })
    }

    @Test
    fun everyAvailableBuiltInRecipeMapsToFiniteNativeBandLevels() {
        val availablePresets = EqualizerPreset.entries.filter {
            ExternalGlobalEqualizerPresetMapper.isMappable(it)
        }
        assertTrue("At least one built-in external preset must be available", availablePresets.isNotEmpty())
        availablePresets.forEach { preset ->
            val mapped = ExternalGlobalEqualizerPresetMapper.mapPreset(
                preset = preset,
                centerFrequenciesHz = nativeCenters,
                minimumLevelMillibels = -1_500,
                maximumLevelMillibels = 1_500
            )
            assertEquals("Unexpected native band count for ${preset.id}", nativeCenters.size, mapped.levelsMillibels.size)
            assertTrue("Out-of-range native level for ${preset.id}", mapped.levelsMillibels.all { it.toInt() in -1_500..1_500 })
            assertTrue("Non-finite gain offset for ${preset.id}", mapped.positiveGainOffsetDb.isFinite())
        }
    }

    @Test
    fun representativeFreeAndOsUltraPresetsKeepDistinctNormalizedNativeContours() {
        val free = ExternalGlobalEqualizerPresetMapper.mapPreset(
            preset = EqualizerPreset.BALANCED_DAILY,
            centerFrequenciesHz = nativeCenters,
            minimumLevelMillibels = -1_500,
            maximumLevelMillibels = 1_500
        )
        val osUltra = ExternalGlobalEqualizerPresetMapper.mapPreset(
            preset = EqualizerPreset.HIP_HOP_STUDIO_PRO,
            centerFrequenciesHz = nativeCenters,
            minimumLevelMillibels = -1_500,
            maximumLevelMillibels = 1_500
        )

        // Remove each curve's common offset so this checks tonal contour shape,
        // rather than only the global headroom attenuation from positive peaks.
        val freeLevels = free.levelsMillibels.map { it.toInt().toFloat() }
        val ultraLevels = osUltra.levelsMillibels.map { it.toInt().toFloat() }
        val freeMean = freeLevels.average().toFloat()
        val ultraMean = ultraLevels.average().toFloat()
        val contourDeltas = freeLevels.indices.map { index ->
            kotlin.math.abs((freeLevels[index] - freeMean) - (ultraLevels[index] - ultraMean))
        }

        assertTrue(
            "Representative Free and OS ULTRA curves should differ in at least three native bands: ${contourDeltas}",
            contourDeltas.count { it >= 25f } >= 3
        )
        assertTrue(
            "Mean normalized contour separation should remain measurable: ${contourDeltas}",
            contourDeltas.average() >= 40.0
        )
        assertTrue(free.levelsMillibels.all { it.toInt() <= 0 })
        assertTrue(osUltra.levelsMillibels.all { it.toInt() <= 0 })
    }

    @Test
    fun combinedResponseIncludesParametricFilters() {
        val flat = TenBandEqualizerProcessor.Settings(
            enabled = true,
            gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { 0f },
            autoHeadroomEnabled = false,
            parametricFilters = ParametricEqDefaults.create()
        )
        val filters = ParametricEqDefaults.create().toMutableList().apply {
            this[0] = ParametricEqBand(enabled = true, type = ParametricFilterType.PEAK, frequencyHz = 230f, q = 2f, gainDb = 5f)
        }
        val withPeq = flat.copy(parametricFilters = filters)
        val withoutPeq = ExternalGlobalEqualizerPresetMapper.mapSettings(flat, nativeCenters, -1_500, 1_500)
        val withPeqMapped = ExternalGlobalEqualizerPresetMapper.mapSettings(withPeq, nativeCenters, -1_500, 1_500)
        assertNotEquals(withoutPeq.levelsMillibels, withPeqMapped.levelsMillibels)
    }

    @Test(expected = IllegalArgumentException::class)
    fun plannedSpatialRecipeCannotBeMappedToExternalAudio() {
        ExternalGlobalEqualizerPresetMapper.mapPreset(
            preset = EqualizerPreset.LIVE_STAGE,
            centerFrequenciesHz = nativeCenters,
            minimumLevelMillibels = -1_500,
            maximumLevelMillibels = 1_500
        )
    }
}
