package com.outersonic.app.device

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

@SuppressLint("NewApi")
class OutputDeviceKindMapperTest {
    @Test
    fun mapsBuiltInSpeaker() {
        assertEquals(
            OutputDeviceKind.PHONE_SPEAKER,
            OutputDeviceKindMapper.fromAndroidType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        )
    }

    @Test
    fun mapsBluetoothA2dp() {
        assertEquals(
            OutputDeviceKind.BLUETOOTH,
            OutputDeviceKindMapper.fromAndroidType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        )
    }

    @Test
    fun mapsBleHeadset() {
        assertEquals(
            OutputDeviceKind.BLUETOOTH_LE,
            OutputDeviceKindMapper.fromAndroidType(AudioDeviceInfo.TYPE_BLE_HEADSET)
        )
    }

    @Test
    fun mapsBleBroadcast() {
        assertEquals(
            OutputDeviceKind.BLUETOOTH_LE,
            OutputDeviceKindMapper.fromAndroidType(AudioDeviceInfo.TYPE_BLE_BROADCAST)
        )
    }

    @Test
    fun mapsUsbHeadset() {
        assertEquals(
            OutputDeviceKind.USB_AUDIO,
            OutputDeviceKindMapper.fromAndroidType(AudioDeviceInfo.TYPE_USB_HEADSET)
        )
    }

    @Test
    fun unknownTypeFallsBackSafely() {
        assertEquals(
            OutputDeviceKind.OTHER,
            OutputDeviceKindMapper.fromAndroidType(-1)
        )
    }
}
