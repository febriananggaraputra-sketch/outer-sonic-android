package com.outersonic.app.audio

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.device.OutputDevice
import com.outersonic.app.device.OutputDeviceKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

@UnstableApi
class DeviceAudioProfileStoreInstrumentedTest {

    @Test
    fun customOsUltraOutputProfilePersistsWithDeviceProfile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = output(OutputDeviceKind.BLUETOOTH, "AirPods Pro")
        val store = DeviceAudioProfileStore(context)
        val expected = DeviceAudioProfileRecommender.recommend(output).copy(
            surroundEnabled = true,
            surroundIntensityPercent = 68f,
            surroundOutputProfile = OsUltraOutputProfile.HEADPHONES_TWS
        )

        try {
            store.delete(output)
            store.save(output, expected)

            val restored = assertNotNullAndReturn(
                DeviceAudioProfileStore(context).load(output)
            )
            assertEquals(true, restored.surroundEnabled)
            assertEquals(68f, restored.surroundIntensityPercent, 0.0001f)
            assertEquals(
                OsUltraOutputProfile.HEADPHONES_TWS,
                restored.surroundOutputProfile
            )
        } finally {
            store.delete(output)
        }
    }

    @Test
    fun schemaV4DeviceProfileMigratesToGeneralStereo() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = output(OutputDeviceKind.BLUETOOTH, "Legacy TWS")
        val preferences = context.getSharedPreferences(
            "outer_sonic_device_audio_profiles",
            Context.MODE_PRIVATE
        )
        val gains = JSONArray().apply { repeat(10) { put(0f) } }
        val encoded = JSONObject().apply {
            put("schemaVersion", 4)
            put("enabled", true)
            put("surroundEnabled", true)
            put("surroundIntensityPercent", 52f)
            put("id", "legacy-profile")
            put("name", "Legacy Device Profile")
            put("description", "Schema v4 migration fixture")
            put("reason", "Existing saved profile before output tuning was introduced")
            put("equalizerGainsDb", gains)
            put("bassDb", 0f)
            put("trebleDb", 0f)
            put("vocalDb", 0f)
        }.toString()
        val key = DeviceAudioProfileKey.forOutput(output)
        val store = DeviceAudioProfileStore(context)

        try {
            preferences.edit().putString(key, encoded).commit()
            val restored = assertNotNullAndReturn(store.load(output))
            assertEquals(true, restored.surroundEnabled)
            assertEquals(52f, restored.surroundIntensityPercent, 0.0001f)
            assertEquals(
                OsUltraOutputProfile.GENERAL_STEREO,
                restored.surroundOutputProfile
            )
        } finally {
            store.delete(output)
        }
    }

    private fun output(kind: OutputDeviceKind, name: String) = OutputDevice(
        id = 24,
        name = name,
        kind = kind,
        androidType = -1
    )

    private fun assertNotNullAndReturn(
        profile: DeviceAudioProfile?
    ): DeviceAudioProfile {
        assertNotNull(profile)
        return profile!!
    }
}
