package com.outersonic.app.feature.player

import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetAvailability
import com.outersonic.app.audio.PresetTier

/**
 * Central OS ULTRA access gate shared by the workspace UI and DSP preset path.
 *
 * Development builds deliberately open currently implemented OS ULTRA features
 * for engineering and listening QA. Release builds never inherit this bypass:
 * they require a verified Owner, an explicit Owner Team permission, or verified
 * Premium entitlement. Presets still marked PLANNED stay unavailable in every
 * build until their required implementation exists.
 */
internal object PremiumAccessPolicy {
    fun canAccessWorkspace(
        membership: PremiumMembershipStatus,
        isDevelopmentBuild: Boolean
    ): Boolean = isDevelopmentBuild || membership.canAccessOsUltra

    fun canApply(
        preset: EqualizerPreset,
        membership: PremiumMembershipStatus,
        isDevelopmentBuild: Boolean = false
    ): Boolean {
        if (preset.isSelectable) return true
        return preset.tier == PresetTier.PREMIUM &&
            preset.availability == PresetAvailability.AVAILABLE &&
            canAccessWorkspace(membership, isDevelopmentBuild)
    }
}
