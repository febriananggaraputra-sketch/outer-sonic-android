package com.outersonic.app.audio

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.util.UnstableApi
import com.outersonic.app.device.OutputDevice
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stable-enough local key for a device profile.
 *
 * Android's AudioDeviceInfo.id can change between connections or process starts,
 * so the persisted key uses the output family and normalized reported product name.
 * A generic Android name intentionally falls back to the output family.
 */
object DeviceAudioProfileKey {
    fun forOutput(output: OutputDevice): String {
        val normalizedName = output.name
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(MAX_NAME_LENGTH)
            .ifBlank { "unnamed" }

        return output.kind.name.lowercase(Locale.ROOT) + "-" + normalizedName
    }

    private const val MAX_NAME_LENGTH = 48
}

/**
 * Stores per-output profiles locally using app-private SharedPreferences.
 * No account, cloud access, or additional Android permission is required.
 */
@UnstableApi
class DeviceAudioProfileStore(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun save(output: OutputDevice, profile: DeviceAudioProfile) {
        preferences.edit()
            .putString(DeviceAudioProfileKey.forOutput(output), encode(profile))
            .apply()
    }

    fun load(output: OutputDevice): DeviceAudioProfile? {
        val stored = preferences.getString(DeviceAudioProfileKey.forOutput(output), null)
            ?: return null
        return decode(stored)
    }

    fun delete(output: OutputDevice) {
        preferences.edit().remove(DeviceAudioProfileKey.forOutput(output)).apply()
    }

    private fun encode(profile: DeviceAudioProfile): String {
        val gains = JSONArray()
        repeat(EQUALIZER_BAND_COUNT) { index ->
            val gain = profile.equalizerGainsDb.getOrNull(index)
                ?.coerceIn(
                    TenBandEqualizerProcessor.MIN_GAIN_DB,
                    TenBandEqualizerProcessor.MAX_GAIN_DB
                ) ?: 0f
            gains.put(gain)
        }

        val parametricFilters = JSONArray()
        repeat(ParametricEqDefaults.BAND_COUNT) { index ->
            val filter = profile.parametricFilters.getOrNull(index)?.sanitized() ?: ParametricEqBand()
            parametricFilters.put(JSONObject().apply {
                put("enabled", filter.enabled)
                put("type", filter.type.name)
                put("frequencyHz", filter.frequencyHz)
                put("q", filter.q)
                put("gainDb", filter.gainDb)
            })
        }

        return JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("enabled", profile.enabled)
            put("surroundEnabled", profile.surroundEnabled)
            put("surroundIntensityPercent", profile.surroundIntensityPercent.coerceIn(0f, 100f))
            put("id", profile.id)
            put("name", profile.name)
            put("description", profile.description)
            put("reason", profile.reason)
            put("equalizerGainsDb", gains)
            put("bassDb", profile.bassDb)
            put("trebleDb", profile.trebleDb)
            put("vocalDb", profile.vocalDb)
            put("preampDb", profile.preampDb.takeIf { it.isFinite() }?.coerceIn(
                TenBandEqualizerProcessor.MIN_PREAMP_DB,
                TenBandEqualizerProcessor.MAX_PREAMP_DB
            ) ?: 0f)
            put("autoHeadroomEnabled", profile.autoHeadroomEnabled)
            put("parametricFilters", parametricFilters)
        }.toString()
    }

    private fun decode(encoded: String): DeviceAudioProfile? = runCatching {
        val json = JSONObject(encoded)
        val version = json.optInt("schemaVersion", -1)
        require(version in 1..SCHEMA_VERSION) { "Unsupported device profile schema: $version" }

        val gains = json.getJSONArray("equalizerGainsDb")
        require(gains.length() == EQUALIZER_BAND_COUNT) { "Invalid equalizer band count" }
        val storedParametricFilters = json.optJSONArray("parametricFilters")
        val parametricFilters = List(ParametricEqDefaults.BAND_COUNT) { index ->
            val item = storedParametricFilters?.optJSONObject(index)
            if (item == null) {
                ParametricEqBand()
            } else {
                val type = runCatching {
                    ParametricFilterType.valueOf(item.optString("type", ParametricFilterType.PEAK.name))
                }.getOrDefault(ParametricFilterType.PEAK)
                ParametricEqBand(
                    enabled = item.optBoolean("enabled", false),
                    type = type,
                    frequencyHz = item.optDouble(
                        "frequencyHz", ParametricEqBand.DEFAULT_FREQUENCY_HZ.toDouble()
                    ).toFloat(),
                    q = item.optDouble("q", ParametricEqBand.DEFAULT_Q.toDouble()).toFloat(),
                    gainDb = item.optDouble("gainDb", 0.0).toFloat()
                ).sanitized()
            }
        }

        DeviceAudioProfile(
            id = json.getString("id"),
            name = json.getString("name"),
            description = json.getString("description"),
            reason = json.getString("reason"),
            equalizerGainsDb = List(EQUALIZER_BAND_COUNT) { index ->
                gains.getDouble(index).toFloat()
                    .coerceIn(TenBandEqualizerProcessor.MIN_GAIN_DB, TenBandEqualizerProcessor.MAX_GAIN_DB)
            },
            bassDb = json.getDouble("bassDb").toFloat().coerceIn(
                TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
                TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB
            ),
            trebleDb = json.getDouble("trebleDb").toFloat().coerceIn(
                TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
                TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB
            ),
            vocalDb = json.getDouble("vocalDb").toFloat().coerceIn(
                TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB,
                TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB
            ),
            preampDb = json.optDouble("preampDb", 0.0).toFloat().let {
                if (it.isFinite()) it.coerceIn(
                    TenBandEqualizerProcessor.MIN_PREAMP_DB,
                    TenBandEqualizerProcessor.MAX_PREAMP_DB
                ) else 0f
            },
            autoHeadroomEnabled = json.optBoolean("autoHeadroomEnabled", true),
            enabled = json.optBoolean("enabled", true),
            surroundEnabled = json.optBoolean("surroundEnabled", false),
            surroundIntensityPercent = json.optDouble(
                "surroundIntensityPercent",
                OsVirtualSurroundProcessor.DEFAULT_INTENSITY_PERCENT.toDouble()
            ).toFloat().coerceIn(0f, 100f),
            parametricFilters = parametricFilters
        )
    }.getOrNull()

    companion object {
        private const val PREFERENCES_NAME = "outer_sonic_device_audio_profiles"
        private const val SCHEMA_VERSION = 4
        private const val EQUALIZER_BAND_COUNT = 10
    }
}
