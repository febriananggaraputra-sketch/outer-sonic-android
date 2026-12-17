package com.outersonic.app.feature.player

import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetAvailability
import com.outersonic.app.audio.PresetTier

/** Central access rule shared by the OS ULTRA preset UI and the DSP apply path. */
internal object PremiumAccessPolicy {
    fun canApply(
        preset: EqualizerPreset,
        membership: PremiumMembershipStatus
    ): Boolean {
        if (preset.isSelectable) return true
        return preset.tier == PresetTier.PREMIUM &&
            preset.availability == PresetAvailability.AVAILABLE &&
            membership.canAccessOsUltra
    }
}
