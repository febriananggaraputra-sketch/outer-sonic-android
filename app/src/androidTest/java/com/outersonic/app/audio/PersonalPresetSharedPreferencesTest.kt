package com.outersonic.app.audio

import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exercises the real app-private SharedPreferences backend on an Android
 * device/emulator. Reopening a store instance verifies persisted JSON can be
 * read back; this does not claim an OS process-restart test.
 */
@UnstableApi
class PersonalPresetSharedPreferencesTest {

    @Test
    fun personalPresetCrudPersistsAcrossFreshStoreInstances() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = UUID.randomUUID().toString().take(8)
        val createdName = "Emulator $token"
        val renamedName = "Persisted $token"
        val expectedSettings = sampleSettings()
        var createdId: String? = null

        try {
            val created = PersonalPresetStore(context).create(
                name = createdName,
                category = PresetCategory.DAILY,
                settings = expectedSettings
            )
            createdId = created.id

            val reopenedStore = PersonalPresetStore(context)
            val restored = reopenedStore.loadAll().single { it.id == created.id }
            assertEquals(createdName, restored.name)
            assertEquals(PresetCategory.DAILY, restored.category)
            assertEquals(expectedSettings, restored.settings)

            PersonalPresetStore(context).rename(created.id, renamedName)
            PersonalPresetStore(context).setFavorite(created.id, true)
            PersonalPresetStore(context).updateCategory(created.id, PresetCategory.ROCK)

            val afterUpdates = PersonalPresetStore(context)
                .loadAll()
                .single { it.id == created.id }
            assertEquals(renamedName, afterUpdates.name)
            assertTrue(afterUpdates.isFavorite)
            assertEquals(PresetCategory.ROCK, afterUpdates.category)
            assertEquals(expectedSettings, afterUpdates.settings)

            PersonalPresetStore(context).delete(created.id)
            assertFalse(
                PersonalPresetStore(context).loadAll().any { it.id == created.id }
            )
        } finally {
            createdId?.let { id ->
                runCatching { PersonalPresetStore(context).delete(id) }
            }
        }
    }

    private fun sampleSettings(): PersonalPresetSettings {
        val filters = ParametricEqDefaults.create().toMutableList()
        filters[1] = ParametricEqBand(
            enabled = true,
            type = ParametricFilterType.HIGH_SHELF,
            frequencyHz = 8_000f,
            q = 0.8f,
            gainDb = 2f
        )
        return PersonalPresetSettings(
            enabled = true,
            gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { index -> index.toFloat() - 3f },
            bassDb = 2f,
            trebleDb = -1f,
            vocalDb = 3f,
            preampDb = -4f,
            autoHeadroomEnabled = true,
            parametricFilters = filters
        ).sanitized()
    }
}
