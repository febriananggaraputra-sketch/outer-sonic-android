package com.outersonic.app.feature.player

import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetAvailability
import com.outersonic.app.audio.PresetTier

/**
 * Keeps Premium candidates unavailable in production. A Debug-only QA switch may
 * audition only Premium recipes whose required implementation state is AVAILABLE.
 */
internal object PremiumPreviewTestAccess {
    fun canApply(
        preset: EqualizerPreset,
        isDebugBuild: Boolean,
        testModeEnabled: Boolean
    ): Boolean {
        if (preset.isSelectable) return true
        return isDebugBuild &&
            testModeEnabled &&
            preset.tier == PresetTier.PREMIUM &&
            preset.availability == PresetAvailability.AVAILABLE
    }
}
