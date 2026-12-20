package com.outersonic.app.ui

import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.feature.player.PremiumAccessPolicy

/**
 * External Audio follows the same access policy as Sound Studio. Its native
 * output EQ can apply the tonal part of an available OS ULTRA recipe, but it
 * never unlocks a planned spatial renderer or bypasses membership checks.
 */
internal fun externalAudioPresetOptions(
    membershipStatus: PremiumMembershipStatus,
    isDevelopmentBuild: Boolean
): List<EqualizerPreset> = EqualizerPreset.entries.filter { preset ->
    PremiumAccessPolicy.canApply(preset, membershipStatus, isDevelopmentBuild)
}

internal fun resolveExternalAudioPresetId(
    preferredPresetId: String?,
    membershipStatus: PremiumMembershipStatus,
    isDevelopmentBuild: Boolean
): String {
    val options = externalAudioPresetOptions(membershipStatus, isDevelopmentBuild)
    return options.firstOrNull { it.id == preferredPresetId }?.id
        ?: options.firstOrNull { it.isSelectable }?.id
        ?: EqualizerPreset.FLAT_REFERENCE.id
}
