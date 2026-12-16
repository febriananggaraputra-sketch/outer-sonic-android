package com.outersonic.app.audio

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class PersonalPresetStoreTest {
    private class InMemoryPreferences : PersonalPresetPreferences {
        private val values = mutableMapOf<String, String>()

        override fun readString(key: String): String? = values[key]

        override fun writeString(key: String, value: String) {
            values[key] = value
        }
    }

    @Test
    fun createReloadRenameDuplicateFavoriteCategorizeAndDelete() {
        val preferences = InMemoryPreferences()
        val store = PersonalPresetStore(preferences)
        val expectedSettings = sampleSettings()

        val created = store.create("  Studio   Mix  ", PresetCategory.ROCK, expectedSettings)
        assertEquals("Studio Mix", created.name)
        assertEquals(PresetCategory.ROCK, created.category)

        // Construct a second store over the same backend to exercise JSON encode/decode.
        val reopenedStore = PersonalPresetStore(preferences)
        val restored = reopenedStore.loadAll().single()
        assertEquals(created.id, restored.id)
        assertEquals(created.name, restored.name)
        assertEquals(expectedSettings, restored.settings)

        val renamed = reopenedStore.rename(restored.id, "  My   Studio  ").single()
        assertEquals("My Studio", renamed.name)

        val duplicate = reopenedStore.duplicate(renamed.id)
        assertEquals("My Studio Copy", duplicate.name)
        assertNotEquals(renamed.id, duplicate.id)
        assertFalse(duplicate.isFavorite)
        assertEquals(renamed.settings, duplicate.settings)

        reopenedStore.setFavorite(duplicate.id, true)
        assertTrue(reopenedStore.loadAll().first().isFavorite)

        reopenedStore.updateCategory(duplicate.id, PresetCategory.PERSONAL)
        val categorized = reopenedStore.loadAll().first { it.id == duplicate.id }
        assertEquals(PresetCategory.DAILY, categorized.category)

        val afterDelete = reopenedStore.delete(renamed.id)
        assertFalse(afterDelete.any { it.id == renamed.id })
        assertEquals(1, reopenedStore.loadAll().size)
    }

    @Test
    fun rejectsInvalidAndCaseInsensitiveDuplicateNames() {
        val store = PersonalPresetStore(InMemoryPreferences())
        store.create("Studio", PresetCategory.DAILY, sampleSettings())

        assertThrows(IllegalArgumentException::class.java) {
            store.create(" studio ", PresetCategory.ROCK, sampleSettings())
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.create("X", PresetCategory.ROCK, sampleSettings())
        }

        val second = store.create("Podcast", PresetCategory.SPEECH, sampleSettings())
        assertThrows(IllegalArgumentException::class.java) {
            store.rename(second.id, "STUDIO")
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.rename("missing-id", "Renamed")
        }
    }

    @Test
    fun enforcesTheFiftyPresetLimitForCreateAndDuplicate() {
        val store = PersonalPresetStore(InMemoryPreferences())
        repeat(PersonalPresetStore.MAX_PRESETS) { index ->
            store.create("Preset " + (index + 1), PresetCategory.DAILY, sampleSettings())
        }

        assertEquals(PersonalPresetStore.MAX_PRESETS, store.loadAll().size)
        assertThrows(IllegalArgumentException::class.java) {
            store.create("Overflow", PresetCategory.DAILY, sampleSettings())
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.duplicate(store.loadAll().first().id)
        }
    }

    @Test
    fun malformedStoredJsonLoadsAsAnEmptyLibraryWithoutCrashing() {
        val preferences = InMemoryPreferences()
        preferences.writeString("personal_presets_json", "{not-json")
        val store = PersonalPresetStore(preferences)

        assertTrue(store.loadAll().isEmpty())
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
