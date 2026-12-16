package com.outersonic.app.device

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo

/**
 * A point-in-time description of an output reported by Android.
 *
 * The presence of an output here does not mean that it is the active route or
 * that Outer Sonic DSP is attached to it.
 */
data class OutputDevice(
    val id: Int,
    val name: String,
    val kind: OutputDeviceKind,
    val androidType: Int
)

enum class OutputDeviceKind(
    val title: String,
    val description: String,
    val sortOrder: Int
) {
    PHONE_SPEAKER("Phone speaker", "Built-in loudspeaker", 0),
    PHONE_EARPIECE("Phone earpiece", "Built-in call earpiece", 1),
    WIRED_HEADSET("Wired headset", "Wired headset with microphone", 2),
    WIRED_HEADPHONES("Wired headphones", "Wired headphones", 3),
    BLUETOOTH("Bluetooth audio", "Bluetooth audio output", 4),
    BLUETOOTH_LE("Bluetooth LE Audio", "Bluetooth Low Energy audio output", 5),
    USB_AUDIO("USB audio", "USB headset, DAC, or audio interface", 6),
    HDMI("HDMI audio", "HDMI or ARC audio output", 7),
    ANALOG_LINE("Analog line", "Analog line-level output", 8),
    DIGITAL_LINE("Digital line", "Digital line-level output", 9),
    DOCK("Dock audio", "Dock-connected audio output", 10),
    OTHER("Other output", "Output type reported by Android", 11)
}

object OutputDeviceKindMapper {
    fun toOutputDevice(device: AudioDeviceInfo): OutputDevice {
        val kind = fromAndroidType(device.type)
        val reportedName = device.productName.toString().trim()
        return OutputDevice(
            id = device.id,
            name = reportedName.ifBlank { kind.title },
            kind = kind,
            androidType = device.type
        )
    }

    @SuppressLint("NewApi")
    fun fromAndroidType(type: Int): OutputDeviceKind = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> OutputDeviceKind.PHONE_SPEAKER
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> OutputDeviceKind.PHONE_EARPIECE
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> OutputDeviceKind.WIRED_HEADSET
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> OutputDeviceKind.WIRED_HEADPHONES

        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> OutputDeviceKind.BLUETOOTH

        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputDeviceKind.USB_AUDIO

        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC -> OutputDeviceKind.HDMI

        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_AUX_LINE -> OutputDeviceKind.ANALOG_LINE

        AudioDeviceInfo.TYPE_LINE_DIGITAL -> OutputDeviceKind.DIGITAL_LINE
        AudioDeviceInfo.TYPE_DOCK -> OutputDeviceKind.DOCK

        // Compile-time integer constants; direct matching keeps this mapper deterministic in JVM tests.
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> OutputDeviceKind.BLUETOOTH_LE

        else -> OutputDeviceKind.OTHER
    }
}
