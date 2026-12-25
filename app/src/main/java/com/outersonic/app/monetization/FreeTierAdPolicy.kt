package com.outersonic.app.monetization

import com.outersonic.app.account.PremiumMembershipStatus

/**
 * Surfaces on which a Free-tier banner may be requested.
 *
 * This is an eligibility guard, not an ad SDK integration. A caller must
 * still provide current network and UMP consent state plus configured AdMob IDs.
 */
enum class AdPlacement {
    HOME,
    FREE_PRESETS,
    INTERNAL_PLAYER,
    DEVICE_CENTER,
    ACCOUNT_MEMBERSHIP,
    HELP_CENTER,
    OS_ULTRA,
    FOREGROUND_NOTIFICATION
}

enum class AdFormat {
    ADAPTIVE_BANNER,
    INTERSTITIAL,
    APP_OPEN,
    REWARDED_VIDEO,
    REWARDED_INTERSTITIAL
}

data class FreeTierAdRequestContext(
    val placement: AdPlacement,
    val format: AdFormat,
    val membership: PremiumMembershipStatus,
    /** Must represent validated Internet access, not merely a connected network interface. */
    val isOnline: Boolean,
    /** Must be sourced from the current UMP ConsentInformation.canRequestAds() value. */
    val consentAllowsAdRequests: Boolean,
    /** True only when both the AdMob app ID and the banner unit ID are configured. */
    val adUnitConfigured: Boolean,
    /** True while any relevant music/video playback is active. */
    val audioPlaybackActive: Boolean
)

object FreeTierAdPolicy {
    private val allowedPlacements = setOf(
        AdPlacement.HOME,
        AdPlacement.FREE_PRESETS
    )

    /**
     * Returns true only for a single eligible banner request on a Free surface.
     * Premium, Owner, and Owner Team accounts are always ad-free.
     */
    fun shouldRequestAd(context: FreeTierAdRequestContext): Boolean {
        if (context.membership.hasPremiumAccess || context.membership.hasOwnerTeamAccess) {
            return false
        }

        return context.placement in allowedPlacements &&
            context.format == AdFormat.ADAPTIVE_BANNER &&
            context.isOnline &&
            context.consentAllowsAdRequests &&
            context.adUnitConfigured &&
            !context.audioPlaybackActive
    }
}
