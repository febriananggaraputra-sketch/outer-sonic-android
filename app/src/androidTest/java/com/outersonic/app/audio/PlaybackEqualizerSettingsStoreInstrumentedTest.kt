package com.outersonic.app.audio

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

@UnstableApi
class PlaybackEqualizerSettingsStoreInstrumentedTest {
    @Test
    fun completeEqualizerSnapshotPersistsAcrossFreshStoreInstances() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PlaybackEqualizerSettingsStore(context)
        val filters = ParametricEqDefaults.create().toMutableList().apply {
            this[0] = ParametricEqBand(
                enabled = true,
                type = ParametricFilterType.LOW_SHELF,
                frequencyHz = 58f,
                q = 0.7f,
                gainDb = 0.3f
            )
            this[3] = ParametricEqBand(
                enabled = true,
                type = ParametricFilterType.PEAK,
                frequencyHz = 2_800f,
                q = 1f,
                gainDb = 0.4f
            )
        }
        val expected = TenBandEqualizerProcessor.Settings(
            enabled = true,
            gainsDb = listOf(1f, 1f, 0f, -1f, 0f, 0f, 1f, 1f, 0f, -1f),
            bassDb = 2.5f,
            trebleDb = -1.5f,
            vocalDb = 1f,
            preampDb = -4f,
            autoHeadroomEnabled = true,
            parametricFilters = filters
        )

        try {
            store.clear()
            store.save(expected)
            store.saveSelectedPresetId("balanced-daily")
            store.saveOsUltraSettings(
                OsVirtualSurroundProcessor.Settings(
                    enabled = true,
                    intensityPercent = 62f,
                    outputProfile = OsUltraOutputProfile.HEADPHONES_TWS
                )
            )

            val reopenedStore = PlaybackEqualizerSettingsStore(context)
            val restored = assertNotNullAndReturn(reopenedStore.load())
            val restoredOsUltra = assertNotNullAndReturnOsUltra(
                PlaybackEqualizerSettingsStore(context).loadOsUltraSettings()
            )

            assertEquals("balanced-daily", reopenedStore.loadSelectedPresetId())
            assertEquals(true, restoredOsUltra.enabled)
            assertEquals(62f, restoredOsUltra.intensityPercent, 0.0001f)
            assertEquals(OsUltraOutputProfile.HEADPHONES_TWS, restoredOsUltra.outputProfile)
            assertEquals(expected.enabled, restored.enabled)
            assertEquals(expected.gainsDb, restored.gainsDb)
            assertEquals(expected.bassDb, restored.bassDb, 0.0001f)
            assertEquals(expected.trebleDb, restored.trebleDb, 0.0001f)
            assertEquals(expected.vocalDb, restored.vocalDb, 0.0001f)
            assertEquals(expected.preampDb, restored.preampDb, 0.0001f)
            assertEquals(expected.autoHeadroomEnabled, restored.autoHeadroomEnabled)
            assertEquals(expected.parametricFilters, restored.parametricFilters)
        } finally {
            store.clear()
        }
    }

    @Test
    fun schemaV1OsUltraSettingsMigrateToGeneralStereoProfile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences(
            "outer_sonic_playback_settings",
            Context.MODE_PRIVATE
        )
        val store = PlaybackEqualizerSettingsStore(context)
        try {
            preferences.edit()
                .putString(
                    "os_ultra_settings_v1",
                    """{"schemaVersion":1,"enabled":true,"intensityPercent":62}"""
                )
                .commit()

            val restored = assertNotNullAndReturnOsUltra(store.loadOsUltraSettings())
            assertEquals(true, restored.enabled)
            assertEquals(62f, restored.intensityPercent, 0.0001f)
            assertEquals(OsUltraOutputProfile.GENERAL_STEREO, restored.outputProfile)
        } finally {
            store.clear()
        }
    }

    private fun assertNotNullAndReturn(
        settings: TenBandEqualizerProcessor.Settings?
    ): TenBandEqualizerProcessor.Settings {
        assertNotNull(settings)
        return settings!!
    }

    private fun assertNotNullAndReturnOsUltra(
        settings: OsVirtualSurroundProcessor.Settings?
    ): OsVirtualSurroundProcessor.Settings {
        assertNotNull(settings)
        return settings!!
    }
}
