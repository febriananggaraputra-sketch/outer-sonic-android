package com.outersonic.app.audio

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.util.UnstableApi
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists the current Internal Player EQ state independently of the Studio UI
 * and MediaSessionService lifetime. This keeps a selected preset/settings intact
 * when the screen is recreated or Android recreates the playback service.
 */
@UnstableApi
class PlaybackEqualizerSettingsStore(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): TenBandEqualizerProcessor.Settings? {
        val encoded = preferences.getString(KEY_SETTINGS, null) ?: return null
        return runCatching {
            val json = JSONObject(encoded)
            require(json.getInt("schemaVersion") == SCHEMA_VERSION)

            val gains = json.getJSONArray("gainsDb")
            require(gains.length() == TenBandEqualizerProcessor.BAND_COUNT)

            val encodedFilters = json.getJSONArray("parametricFilters")
            require(encodedFilters.length() == TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT)

            val filters = List(TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT) { index ->
                val item = encodedFilters.getJSONObject(index)
                val type = runCatching {
                    ParametricFilterType.valueOf(
                        item.optString("type", ParametricFilterType.PEAK.name)
                    )
                }.getOrDefault(ParametricFilterType.PEAK)

                ParametricEqBand(
                    enabled = item.optBoolean("enabled", false),
                    type = type,
                    frequencyHz = item.optDouble(
                        "frequencyHz",
                        ParametricEqBand.DEFAULT_FREQUENCY_HZ.toDouble()
                    ).toFloat(),
                    q = item.optDouble("q", ParametricEqBand.DEFAULT_Q.toDouble()).toFloat(),
                    gainDb = item.optDouble("gainDb", 0.0).toFloat()
                ).sanitized()
            }

            TenBandEqualizerProcessor.Settings(
                enabled = json.optBoolean("enabled", true),
                gainsDb = List(TenBandEqualizerProcessor.BAND_COUNT) { index ->
                    gains.getDouble(index).toFloat()
                },
                bassDb = json.optDouble("bassDb", 0.0).toFloat(),
                trebleDb = json.optDouble("trebleDb", 0.0).toFloat(),
                vocalDb = json.optDouble("vocalDb", 0.0).toFloat(),
                preampDb = json.optDouble("preampDb", 0.0).toFloat(),
                autoHeadroomEnabled = json.optBoolean("autoHeadroomEnabled", true),
                parametricFilters = filters
            )
        }.getOrNull()
    }

    fun save(settings: TenBandEqualizerProcessor.Settings) {
        val gains = JSONArray()
        repeat(TenBandEqualizerProcessor.BAND_COUNT) { index ->
            val gain = settings.gainsDb.getOrNull(index)
                ?.takeIf(Float::isFinite)
                ?.coerceIn(
                    TenBandEqualizerProcessor.MIN_GAIN_DB,
                    TenBandEqualizerProcessor.MAX_GAIN_DB
                ) ?: 0f
            gains.put(gain)
        }

        val filters = JSONArray()
        repeat(TenBandEqualizerProcessor.PARAMETRIC_BAND_COUNT) { index ->
            val filter = settings.parametricFilters.getOrNull(index)?.sanitized()
                ?: ParametricEqBand()
            filters.put(JSONObject().apply {
                put("enabled", filter.enabled)
                put("type", filter.type.name)
                put("frequencyHz", filter.frequencyHz)
                put("q", filter.q)
                put("gainDb", filter.gainDb)
            })
        }

        val encoded = JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("enabled", settings.enabled)
            put("gainsDb", gains)
            put("bassDb", safeGain(
                settings.bassDb,
                TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
                TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB
            ))
            put("trebleDb", safeGain(
                settings.trebleDb,
                TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
                TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB
            ))
            put("vocalDb", safeGain(
                settings.vocalDb,
                TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
                TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB
            ))
            put("preampDb", safeGain(
                settings.preampDb,
                TenBandEqualizerProcessor.MIN_PREAMP_DB,
                TenBandEqualizerProcessor.MAX_PREAMP_DB
            ))
            put("autoHeadroomEnabled", settings.autoHeadroomEnabled)
            put("parametricFilters", filters)
        }.toString()

        preferences.edit().putString(KEY_SETTINGS, encoded).apply()
    }

    fun loadSelectedPresetId(): String? =
        preferences.getString(KEY_SELECTED_PRESET_ID, null)

    fun saveSelectedPresetId(presetId: String?) {
        val editor = preferences.edit()
        if (presetId.isNullOrBlank()) {
            editor.remove(KEY_SELECTED_PRESET_ID)
        } else {
            editor.putString(KEY_SELECTED_PRESET_ID, presetId)
        }
        editor.apply()
    }

    fun loadOsUltraSettings(): OsVirtualSurroundProcessor.Settings? {
        val encoded = preferences.getString(KEY_OS_ULTRA_SETTINGS, null) ?: return null
        return runCatching {
            val json = JSONObject(encoded)
            val schemaVersion = json.getInt("schemaVersion")
            require(schemaVersion in 1..OS_ULTRA_SCHEMA_VERSION)
            val intensity = json.optDouble(
                "intensityPercent",
                OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT.toDouble()
            ).toFloat()
            OsVirtualSurroundProcessor.Settings(
                enabled = json.optBoolean("enabled", false),
                intensityPercent = if (intensity.isFinite()) {
                    intensity.coerceIn(
                        OsVirtualSurroundProcessor.MIN_INTENSITY_PERCENT,
                        OsVirtualSurroundProcessor.MAX_INTENSITY_PERCENT
                    )
                } else {
                    OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT
                },
                outputProfile = if (schemaVersion >= 2) {
                    runCatching {
                        OsUltraOutputProfile.valueOf(json.optString("outputProfile"))
                    }.getOrDefault(OsUltraOutputProfile.GENERAL_STEREO)
                } else {
                    OsUltraOutputProfile.GENERAL_STEREO
                }
            )
        }.getOrNull()
    }

    fun saveOsUltraSettings(settings: OsVirtualSurroundProcessor.Settings) {
        val intensity = settings.intensityPercent.takeIf(Float::isFinite)
            ?.coerceIn(
                OsVirtualSurroundProcessor.MIN_INTENSITY_PERCENT,
                OsVirtualSurroundProcessor.MAX_INTENSITY_PERCENT
            ) ?: OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT
        val encoded = JSONObject().apply {
            put("schemaVersion", OS_ULTRA_SCHEMA_VERSION)
            put("enabled", settings.enabled)
            put("intensityPercent", intensity)
            put("outputProfile", settings.outputProfile.name)
        }.toString()
        preferences.edit().putString(KEY_OS_ULTRA_SETTINGS, encoded).apply()
    }

    fun clear() {
        preferences.edit()
            .remove(KEY_SETTINGS)
            .remove(KEY_SELECTED_PRESET_ID)
            .remove(KEY_OS_ULTRA_SETTINGS)
            .apply()
    }

    private fun safeGain(value: Float, minimum: Float, maximum: Float): Float =
        if (value.isFinite()) value.coerceIn(minimum, maximum) else 0f

    companion object {
        private const val PREFERENCES_NAME = "outer_sonic_playback_settings"
        private const val KEY_SETTINGS = "internal_player_equalizer_v1"
        private const val KEY_SELECTED_PRESET_ID = "internal_player_selected_preset_id"
        private const val KEY_OS_ULTRA_SETTINGS = "os_ultra_settings_v1"
        private const val OS_ULTRA_SCHEMA_VERSION = 2
        private const val SCHEMA_VERSION = 1
    }
}
