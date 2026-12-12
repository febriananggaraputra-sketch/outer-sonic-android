package com.outersonic.app.audio

import com.outersonic.app.device.OutputDevice

/**
 * Resolves a route reported by the Internal Player to the available-output
 * inventory. Ambiguous or multi-device routes are deliberately not guessed.
 */
object ActiveOutputRouteMatcher {
    fun uniqueAvailableMatch(
        routedOutputs: List<OutputDevice>?,
        availableOutputs: List<OutputDevice>
    ): OutputDevice? {
        val routedOutput = routedOutputs?.singleOrNull() ?: return null
        val routeKey = DeviceAudioProfileKey.forOutput(routedOutput)
        return availableOutputs
            .filter { DeviceAudioProfileKey.forOutput(it) == routeKey }
            .singleOrNull()
    }
}
