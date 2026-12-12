package com.outersonic.app.audio

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.util.UnstableApi
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

private fun safePersonalGain(value: Float, minimum: Float, maximum: Float): Float =
    if (value.isFinite()) value.coerceIn(minimum, maximum) else 0f

/**
 * Snapshot of all Internal Player EQ and tone settings saved in a Personal preset.
 * Spatial rendering is deliberately kept separate from music-EQ presets.
 */
@UnstableApi
data class PersonalPresetSettings(
    val enabled: Boolean,
    val gainsDb: List<Float>,
    val bassDb: Float,
    val trebleDb: Float,
    val vocalDb: Float,
    val preampDb: Float,
    val autoHeadroomEnabled: Boolean,
    val parametricFilters: List<ParametricEqBand>
) {
    fun sanitized(): PersonalPresetSettings = copy(
        gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { index ->
            gainsDb.getOrNull(index)?.takeIf { it.isFinite() }
                ?.coerceIn(TenBandEqualizerProcessor.MIN_GAIN_DB, TenBandEqualizerProcessor.MAX_GAIN_DB) ?: 0f
        },
        bassDb = safePersonalGain(bassDb, TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
            TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB),
        trebleDb = safePersonalGain(trebleDb, TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
            TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB),
        vocalDb = safePersonalGain(vocalDb, TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
            TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB),
        preampDb = safePersonalGain(preampDb, TenBandEqualizerProcessor.MIN_PREAMP_DB,
            TenBandEqualizerProcessor.MAX_PREAMP_DB),
        parametricFilters = List(ParametricEqDefaults.BAND_COUNT) { index ->
            parametricFilters.getOrNull(index)?.sanitized() ?: ParametricEqBand()
        }
    )

    fun toProcessorSettings(): TenBandEqualizerProcessor.Settings {
        val safe = sanitized()
        return TenBandEqualizerProcessor.Settings(
            enabled = safe.enabled,
            gainsDb = safe.gainsDb,
            bassDb = safe.bassDb,
            trebleDb = safe.trebleDb,
            vocalDb = safe.vocalDb,
            preampDb = safe.preampDb,
            autoHeadroomEnabled = safe.autoHeadroomEnabled,
            parametricFilters = safe.parametricFilters
        )
    }

    companion object {
        fun from(settings: TenBandEqualizerProcessor.Settings): PersonalPresetSettings =
            PersonalPresetSettings(
                enabled = settings.enabled,
                gainsDb = settings.gainsDb,
                bassDb = settings.bassDb,
                trebleDb = settings.trebleDb,
                vocalDb = settings.vocalDb,
                preampDb = settings.preampDb,
                autoHeadroomEnabled = settings.autoHeadroomEnabled,
                parametricFilters = settings.parametricFilters
            ).sanitized()
    }
}

@UnstableApi
data class PersonalAudioPreset(
    val id: String,
    val name: String,
    val category: PresetCategory,
    val settings: PersonalPresetSettings,
    val isFavorite: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val version: Int = 1
)

/**
 * App-private, offline-first Personal preset store.
 *
 * It never exports settings or syncs them to a remote service. Writes use a
 * single JSON document in SharedPreferences and validate every loaded value.
 */
internal interface PersonalPresetPreferences {
    fun readString(key: String): String?
    fun writeString(key: String, value: String)
}

@UnstableApi
class PersonalPresetStore internal constructor(
    private val preferences: PersonalPresetPreferences
) {
    constructor(context: Context) : this(
        SharedPreferencesPresetPreferences(
            context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        )
    )

    private class SharedPreferencesPresetPreferences(
        private val delegate: SharedPreferences
    ) : PersonalPresetPreferences {
        override fun readString(key: String): String? = delegate.getString(key, null)

        override fun writeString(key: String, value: String) {
            delegate.edit().putString(key, value).apply()
        }
    }

    fun loadAll(): List<PersonalAudioPreset> = readAll()
        .sortedWith(compareByDescending<PersonalAudioPreset> { it.isFavorite }
            .thenByDescending { it.updatedAtEpochMs })

    fun create(
        name: String,
        category: PresetCategory,
        settings: PersonalPresetSettings
    ): PersonalAudioPreset {
        val normalizedName = validateName(name)
        val existing = readAll()
        require(existing.size < MAX_PRESETS) { "Personal preset limit reached." }
        require(existing.none { it.name.equals(normalizedName, ignoreCase = true) }) {
            "A personal preset with this name already exists."
        }
        val now = System.currentTimeMillis()
        val preset = PersonalAudioPreset(
            id = UUID.randomUUID().toString(),
            name = normalizedName,
            category = safeCategory(category),
            settings = settings.sanitized(),
            isFavorite = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        writeAll(existing + preset)
        return preset
    }

    fun rename(id: String, name: String): List<PersonalAudioPreset> {
        val normalizedName = validateName(name)
        val existing = readAll()
        require(existing.none { it.id != id && it.name.equals(normalizedName, ignoreCase = true) }) {
            "A personal preset with this name already exists."
        }
        val now = System.currentTimeMillis()
        val updated = existing.map { preset ->
            if (preset.id == id) preset.copy(name = normalizedName, updatedAtEpochMs = now) else preset
        }
        require(updated.any { it.id == id }) { "Personal preset was not found." }
        writeAll(updated)
        return loadAll()
    }

    fun duplicate(id: String): PersonalAudioPreset {
        val existing = readAll()
        require(existing.size < MAX_PRESETS) { "Personal preset limit reached." }
        val original = existing.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Personal preset was not found.")
        var suffixNumber = 1
        var name: String
        do {
            val suffix = if (suffixNumber == 1) " Copy" else " Copy $suffixNumber"
            name = original.name.take(MAX_NAME_LENGTH - suffix.length).trimEnd() + suffix
            suffixNumber++
        } while (existing.any { it.name.equals(name, ignoreCase = true) })
        val now = System.currentTimeMillis()
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = name,
            isFavorite = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        writeAll(existing + copy)
        return copy
    }

    fun setFavorite(id: String, favorite: Boolean): List<PersonalAudioPreset> =
        updateOne(id) { it.copy(isFavorite = favorite, updatedAtEpochMs = System.currentTimeMillis()) }

    fun updateCategory(id: String, category: PresetCategory): List<PersonalAudioPreset> =
        updateOne(id) { it.copy(category = safeCategory(category), updatedAtEpochMs = System.currentTimeMillis()) }

    fun delete(id: String): List<PersonalAudioPreset> {
        val updated = readAll().filterNot { it.id == id }
        writeAll(updated)
        return loadAll()
    }

    private fun updateOne(
        id: String,
        transform: (PersonalAudioPreset) -> PersonalAudioPreset
    ): List<PersonalAudioPreset> {
        var found = false
        val updated = readAll().map { preset ->
            if (preset.id == id) {
                found = true
                transform(preset)
            } else preset
        }
        require(found) { "Personal preset was not found." }
        writeAll(updated)
        return loadAll()
    }

    private fun readAll(): List<PersonalAudioPreset> {
        val stored = preferences.readString(KEY_PRESETS) ?: return emptyList()
        return runCatching {
            val array = JSONArray(stored)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    decode(item)?.let(::add)
                    if (size >= MAX_PRESETS) break
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeAll(presets: List<PersonalAudioPreset>) {
        val array = JSONArray()
        presets.take(MAX_PRESETS).forEach { preset -> array.put(encode(preset)) }
        preferences.writeString(KEY_PRESETS, array.toString())
    }

    private fun encode(preset: PersonalAudioPreset): JSONObject {
        val safe = preset.settings.sanitized()
        val gains = JSONArray().apply { safe.gainsDb.forEach { put(it) } }
        val filters = JSONArray().apply {
            safe.parametricFilters.forEach { filter ->
                put(JSONObject().apply {
                    put("enabled", filter.enabled)
                    put("type", filter.type.name)
                    put("frequencyHz", filter.frequencyHz)
                    put("q", filter.q)
                    put("gainDb", filter.gainDb)
                })
            }
        }
        return JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("id", preset.id)
            put("name", validateName(preset.name))
            put("category", safeCategory(preset.category).name)
            put("favorite", preset.isFavorite)
            put("createdAtEpochMs", preset.createdAtEpochMs)
            put("updatedAtEpochMs", preset.updatedAtEpochMs)
            put("version", preset.version)
            put("settings", JSONObject().apply {
                put("enabled", safe.enabled)
                put("equalizerGainsDb", gains)
                put("bassDb", safe.bassDb)
                put("trebleDb", safe.trebleDb)
                put("vocalDb", safe.vocalDb)
                put("preampDb", safe.preampDb)
                put("autoHeadroomEnabled", safe.autoHeadroomEnabled)
                put("parametricFilters", filters)
            })
        }
    }

    private fun decode(item: JSONObject): PersonalAudioPreset? = runCatching {
        require(item.optInt("schemaVersion", -1) == SCHEMA_VERSION)
        val settingsJson = item.getJSONObject("settings")
        val gainsJson = settingsJson.getJSONArray("equalizerGainsDb")
        require(gainsJson.length() == TenBandEqualizerProcessor.BAND_COUNT)
        val filterJson = settingsJson.optJSONArray("parametricFilters")
        val filters = List(ParametricEqDefaults.BAND_COUNT) { index ->
            val json = filterJson?.optJSONObject(index)
            if (json == null) ParametricEqBand() else {
                val type = runCatching {
                    ParametricFilterType.valueOf(json.optString("type", ParametricFilterType.PEAK.name))
                }.getOrDefault(ParametricFilterType.PEAK)
                ParametricEqBand(
                    enabled = json.optBoolean("enabled", false),
                    type = type,
                    frequencyHz = json.optDouble("frequencyHz",
                        ParametricEqBand.DEFAULT_FREQUENCY_HZ.toDouble()).toFloat(),
                    q = json.optDouble("q", ParametricEqBand.DEFAULT_Q.toDouble()).toFloat(),
                    gainDb = json.optDouble("gainDb", 0.0).toFloat()
                ).sanitized()
            }
        }
        val category = runCatching {
            PresetCategory.valueOf(item.optString("category", PresetCategory.DAILY.name))
        }.getOrDefault(PresetCategory.DAILY)
        PersonalAudioPreset(
            id = item.getString("id"),
            name = validateName(item.getString("name")),
            category = safeCategory(category),
            settings = PersonalPresetSettings(
                enabled = settingsJson.optBoolean("enabled", true),
                gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { index ->
                    gainsJson.optDouble(index, 0.0).toFloat()
                },
                bassDb = settingsJson.optDouble("bassDb", 0.0).toFloat(),
                trebleDb = settingsJson.optDouble("trebleDb", 0.0).toFloat(),
                vocalDb = settingsJson.optDouble("vocalDb", 0.0).toFloat(),
                preampDb = settingsJson.optDouble("preampDb", 0.0).toFloat(),
                autoHeadroomEnabled = settingsJson.optBoolean("autoHeadroomEnabled", true),
                parametricFilters = filters
            ).sanitized(),
            isFavorite = item.optBoolean("favorite", false),
            createdAtEpochMs = item.optLong("createdAtEpochMs", 0L).coerceAtLeast(0L),
            updatedAtEpochMs = item.optLong("updatedAtEpochMs", 0L).coerceAtLeast(0L),
            version = item.optInt("version", 1).coerceAtLeast(1)
        )
    }.getOrNull()

    private fun validateName(value: String): String {
        val safe = value.trim().replace(Regex("\\s+"), " ")
        require(safe.length in MIN_NAME_LENGTH..MAX_NAME_LENGTH) {
            "Preset names must contain $MIN_NAME_LENGTH–$MAX_NAME_LENGTH characters."
        }
        return safe
    }

    private fun safeCategory(category: PresetCategory): PresetCategory =
        if (category == PresetCategory.PERSONAL) PresetCategory.DAILY else category

    companion object {
        const val MAX_PRESETS = 50
        private const val PREFERENCES_NAME = "outer_sonic_personal_presets"
        private const val KEY_PRESETS = "personal_presets_json"
        private const val SCHEMA_VERSION = 1
        private const val MIN_NAME_LENGTH = 2
        private const val MAX_NAME_LENGTH = 40
    }
}

