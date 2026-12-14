package com.outersonic.app.audio

import com.outersonic.app.device.OutputDevice
import java.util.Locale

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
