package com.outersonic.app.audio

import com.outersonic.app.device.OutputDevice
import com.outersonic.app.device.OutputDeviceKind

/**
 * A conservative starting curve chosen from Android-reported output metadata.
 *
 * These profiles are not acoustic measurements or device-specific calibration.
 * Users can refine the curve with the equalizer after applying it.
 */
data class DeviceAudioProfile(
    val id: String,
    val name: String,
    val description: String,
    val reason: String,
    val equalizerGainsDb: List<Float>,
    val bassDb: Float,
    val trebleDb: Float,
    val vocalDb: Float,
    val preampDb: Float = 0f,
    val autoHeadroomEnabled: Boolean = true,
    val enabled: Boolean = true,
    val surroundEnabled: Boolean = false,
    val surroundIntensityPercent: Float = 40f,
    val parametricFilters: List<ParametricEqBand> = ParametricEqDefaults.create(),
    val surroundOutputProfile: OsUltraOutputProfile = OsUltraOutputProfile.GENERAL_STEREO
)

object DeviceAudioProfileRecommender {
    private val flat = List(10) { 0f }

    fun recommend(output: OutputDevice): DeviceAudioProfile = when (output.kind) {
        OutputDeviceKind.PHONE_SPEAKER -> phoneSpeaker()
        OutputDeviceKind.PHONE_EARPIECE -> voiceEarpiece()
        OutputDeviceKind.WIRED_HEADSET,
        OutputDeviceKind.WIRED_HEADPHONES -> wiredBalanced()
        OutputDeviceKind.BLUETOOTH,
        OutputDeviceKind.BLUETOOTH_LE -> recommendBluetooth(output.name)
        OutputDeviceKind.USB_AUDIO -> usbNeutral()
        OutputDeviceKind.HDMI,
        OutputDeviceKind.ANALOG_LINE,
        OutputDeviceKind.DIGITAL_LINE,
        OutputDeviceKind.DOCK,
        OutputDeviceKind.OTHER -> neutralExternal()
    }

    private fun recommendBluetooth(reportedName: String): DeviceAudioProfile {
        val name = reportedName.lowercase()
        return when {
            listOf("airpods", "earbuds", "earbud", "tws", "buds", "in-ear")
                .any { token -> name.contains(token) } -> twsBalanced()
            listOf("speaker", "soundbar", "boombox", "partybox")
                .any { token -> name.contains(token) } -> bluetoothSpeaker()
            listOf("headphone", "headset", "over-ear")
                .any { token -> name.contains(token) } -> wiredBalanced(
                    id = "bluetooth-headphones",
                    name = "Bluetooth Headphones — Balanced",
                    reason = "Android's reported product name suggests headphones. A near-flat curve is the safest starting point without acoustic measurements."
                )
            else -> neutralExternal(
                id = "bluetooth-neutral",
                name = "Bluetooth Audio — Neutral",
                reason = "Android reports a Bluetooth output but does not identify its acoustic form factor clearly, so a neutral curve is recommended."
            )
        }
    }

    private fun phoneSpeaker() = DeviceAudioProfile(
        id = "phone-speaker",
        name = "Phone Speaker — Clear",
        description = "Controlled low end with a little extra speech presence.",
        reason = "The connected output is reported as a built-in phone speaker. The curve avoids heavy sub-bass boosts that small speakers may not reproduce.",
        equalizerGainsDb = listOf(-5f, -2f, -1f, 0.5f, 0.5f, 1f, 1.5f, 0.5f, -0.5f, -2f),
        bassDb = -1.5f,
        trebleDb = -0.5f,
        vocalDb = 1.5f
    )

    private fun voiceEarpiece() = DeviceAudioProfile(
        id = "phone-earpiece",
        name = "Earpiece — Speech Clarity",
        description = "A mild presence lift for spoken audio.",
        reason = "Android reports the built-in earpiece. This is a playback starting profile, not a call-path enhancement.",
        equalizerGainsDb = listOf(-4f, -3f, -2f, -1f, 0f, 1f, 1.5f, 1f, 0f, -1f),
        bassDb = -2f,
        trebleDb = 0f,
        vocalDb = 1.5f
    )

    private fun wiredBalanced(
        id: String = "wired-balanced",
        name: String = "Wired Headphones — Balanced",
        reason: String = "A wired headphone output is reported. A near-flat starting point avoids assuming a frequency response that has not been measured."
    ) = DeviceAudioProfile(
        id = id,
        name = name,
        description = "Neutral baseline for wired headphones and headsets.",
        reason = reason,
        equalizerGainsDb = flat,
        bassDb = 0f,
        trebleDb = 0f,
        vocalDb = 0f
    )

    private fun twsBalanced() = DeviceAudioProfile(
        id = "tws-balanced",
        name = "TWS / Earbuds — Balanced",
        description = "A restrained low-end and presence adjustment.",
        reason = "The Bluetooth product name suggests earbuds or TWS. This is a generic starting curve, not an AirPods or model-specific calibration.",
        equalizerGainsDb = listOf(0.5f, 1f, 0.5f, 0f, 0f, 0f, 0.5f, 0.5f, 0f, 0f),
        bassDb = 0.5f,
        trebleDb = 0.5f,
        vocalDb = 0.5f
    )

    private fun bluetoothSpeaker() = DeviceAudioProfile(
        id = "bluetooth-speaker",
        name = "Bluetooth Speaker — Balanced",
        description = "Moderate body and vocal presence without large bass boosts.",
        reason = "The Bluetooth product name suggests a speaker. No speaker response measurement is available, so adjustments remain modest.",
        equalizerGainsDb = listOf(-2f, 0.5f, 1f, 0.5f, 0f, 0.5f, 1f, 0.5f, 0f, -0.5f),
        bassDb = 1f,
        trebleDb = 0f,
        vocalDb = 0.5f
    )

    private fun usbNeutral() = DeviceAudioProfile(
        id = "usb-neutral",
        name = "USB Audio — Neutral",
        description = "Clean baseline for USB DACs and audio interfaces.",
        reason = "Android reports a USB audio output. The connected DAC or interface does not reveal the response of the headphones or speakers attached to it.",
        equalizerGainsDb = flat,
        bassDb = 0f,
        trebleDb = 0f,
        vocalDb = 0f
    )

    private fun neutralExternal(
        id: String = "external-neutral",
        name: String = "External Audio — Neutral",
        reason: String = "The output category does not provide enough information for a tonal correction, so a neutral profile is recommended."
    ) = DeviceAudioProfile(
        id = id,
        name = name,
        description = "Neutral starting point for an output with unknown acoustic characteristics.",
        reason = reason,
        equalizerGainsDb = flat,
        bassDb = 0f,
        trebleDb = 0f,
        vocalDb = 0f
    )
}
