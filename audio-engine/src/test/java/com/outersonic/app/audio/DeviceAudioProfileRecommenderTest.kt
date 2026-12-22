package com.outersonic.app.audio

import androidx.media3.common.util.UnstableApi
import com.outersonic.app.device.OutputDevice
import com.outersonic.app.device.OutputDeviceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class DeviceAudioProfileRecommenderTest {

    @Test
    fun recommendsConservativePhoneSpeakerCurve() {
        val profile = DeviceAudioProfileRecommender.recommend(
            output(OutputDeviceKind.PHONE_SPEAKER, "Built-in speaker")
        )

        assertEquals("phone-speaker", profile.id)
        assertTrue(profile.equalizerGainsDb[0] < 0f)
        assertTrue(profile.vocalDb > 0f)
    }

    @Test
    fun recognizesAirPodsProductNameAsGenericTwsCategory() {
        val profile = DeviceAudioProfileRecommender.recommend(
            output(OutputDeviceKind.BLUETOOTH, "AirPods Pro")
        )

        assertEquals("tws-balanced", profile.id)
        assertTrue(profile.reason.contains("not an AirPods", ignoreCase = true))
    }

    @Test
    fun recognizesBluetoothSpeakerByReportedName() {
        val profile = DeviceAudioProfileRecommender.recommend(
            output(OutputDeviceKind.BLUETOOTH, "Portable Bluetooth Speaker")
        )

        assertEquals("bluetooth-speaker", profile.id)
    }

    @Test
    fun unknownBluetoothNameGetsNeutralCurve() {
        val profile = DeviceAudioProfileRecommender.recommend(
            output(OutputDeviceKind.BLUETOOTH, "BT Audio")
        )

        assertEquals("bluetooth-neutral", profile.id)
        assertTrue(profile.equalizerGainsDb.all { it == 0f })
    }

    @Test
    fun usbDacGetsNeutralStartingPoint() {
        val profile = DeviceAudioProfileRecommender.recommend(
            output(OutputDeviceKind.USB_AUDIO, "USB DAC")
        )

        assertEquals("usb-neutral", profile.id)
        assertTrue(profile.equalizerGainsDb.all { it == 0f })
    }

    @Test
    fun allRecommendedSettingsStayWithinDspLimits() {
        val outputs = listOf(
            output(OutputDeviceKind.PHONE_SPEAKER, "Speaker"),
            output(OutputDeviceKind.PHONE_EARPIECE, "Earpiece"),
            output(OutputDeviceKind.WIRED_HEADSET, "Wired"),
            output(OutputDeviceKind.BLUETOOTH, "AirPods Pro"),
            output(OutputDeviceKind.BLUETOOTH_LE, "Bluetooth Speaker"),
            output(OutputDeviceKind.USB_AUDIO, "USB Audio"),
            output(OutputDeviceKind.OTHER, "Unknown")
        )

        outputs.forEach { output ->
            val profile = DeviceAudioProfileRecommender.recommend(output)
            assertEquals(10, profile.equalizerGainsDb.size)
            profile.equalizerGainsDb.forEach { gain ->
                assertTrue(gain in TenBandEqualizerProcessor.MIN_GAIN_DB..TenBandEqualizerProcessor.MAX_GAIN_DB)
            }
            assertTrue(profile.bassDb in TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB..TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB)
            assertTrue(profile.trebleDb in TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB..TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB)
            assertTrue(profile.vocalDb in TenBandEqualizerProcessor.MIN_TONE_ENHANCEMENT_DB..TenBandEqualizerProcessor.MAX_TONE_ENHANCEMENT_DB)
        }
    }

    @Test
    fun applyingProfileUpdatesRealDspSettings() {
        val profile = DeviceAudioProfileRecommender.recommend(
            output(OutputDeviceKind.PHONE_SPEAKER, "Built-in speaker")
        )
        val processor = TenBandEqualizerProcessor()

        processor.applyDeviceProfile(profile)
        val settings = processor.snapshot()

        assertTrue(settings.enabled)
        assertEquals(profile.equalizerGainsDb, settings.gainsDb)
        assertEquals(profile.bassDb, settings.bassDb)
        assertEquals(profile.trebleDb, settings.trebleDb)
        assertEquals(profile.vocalDb, settings.vocalDb)
        assertEquals(profile.enabled, settings.enabled)
    }

    @Test
    fun applyingSavedBypassProfileKeepsDspDisabled() {
        val profile = DeviceAudioProfileRecommender.recommend(
            output(OutputDeviceKind.PHONE_SPEAKER, "Built-in speaker")
        ).copy(enabled = false)
        val processor = TenBandEqualizerProcessor()

        processor.applyDeviceProfile(profile)

        assertFalse(processor.snapshot().enabled)
    }

    @Test
    fun applyingSavedDeviceProfileRestoresOsUltraOutputTuning() {
        val output = output(OutputDeviceKind.BLUETOOTH, "AirPods Pro")
        val profile = DeviceAudioProfileRecommender.recommend(output).copy(
            surroundEnabled = true,
            surroundIntensityPercent = 68f,
            surroundOutputProfile = OsUltraOutputProfile.HEADPHONES_TWS
        )
        val processor = OsVirtualSurroundProcessor()
        var settingsObserverCalls = 0
        processor.onSettingsChanged = { settingsObserverCalls++ }

        processor.applyDeviceProfile(profile)

        assertTrue(processor.snapshot().enabled)
        assertEquals(68f, processor.snapshot().intensityPercent, 0.0001f)
        assertEquals(
            OsUltraOutputProfile.HEADPHONES_TWS,
            processor.snapshot().outputProfile
        )
        assertEquals("Applying one device profile emits one complete snapshot", 1, settingsObserverCalls)
    }

    @Test
    fun profileKeyIgnoresTransientAndroidDeviceId() {
        val first = output(OutputDeviceKind.BLUETOOTH, "AirPods Pro", id = 11)
        val second = output(OutputDeviceKind.BLUETOOTH, "AirPods Pro", id = 73)

        assertEquals(
            DeviceAudioProfileKey.forOutput(first),
            DeviceAudioProfileKey.forOutput(second)
        )
    }

    @Test
    fun profileKeySeparatesDeviceFamilies() {
        val bluetooth = output(OutputDeviceKind.BLUETOOTH, "USB Audio")
        val usb = output(OutputDeviceKind.USB_AUDIO, "USB Audio")

        assertTrue(DeviceAudioProfileKey.forOutput(bluetooth) != DeviceAudioProfileKey.forOutput(usb))
    }

    @Test
    fun profileKeyNormalizesReportedDeviceName() {
        val mixedCase = output(OutputDeviceKind.BLUETOOTH, "  AirPods   Pro  ", id = 1)
        val normalized = output(OutputDeviceKind.BLUETOOTH, "airpods pro", id = 2)

        assertEquals(
            DeviceAudioProfileKey.forOutput(mixedCase),
            DeviceAudioProfileKey.forOutput(normalized)
        )
    }

    private fun output(kind: OutputDeviceKind, name: String, id: Int = 1) = OutputDevice(
        id = id,
        name = name,
        kind = kind,
        androidType = -1
    )
}
