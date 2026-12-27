package com.outersonic.app.monetization

import com.outersonic.app.account.OwnerTeamPermission
import com.outersonic.app.account.OwnerTeamRole
import com.outersonic.app.account.PremiumMembershipStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeTierAdPolicyTest {

    @Test
    fun freeAccountMayRequestBannerOnHomeAndFreePresetsWhenEligible() {
        assertTrue(FreeTierAdPolicy.shouldRequestAd(context(placement = AdPlacement.HOME)))
        assertTrue(FreeTierAdPolicy.shouldRequestAd(context(placement = AdPlacement.FREE_PRESETS)))
    }

    @Test
    fun sensitiveSurfacesNeverRequestAds() {
        val blocked = AdPlacement.entries - setOf(AdPlacement.HOME, AdPlacement.FREE_PRESETS)
        blocked.forEach { placement ->
            assertFalse(
                "Ads must be blocked on $placement",
                FreeTierAdPolicy.shouldRequestAd(context(placement = placement))
            )
        }
    }

    @Test
    fun onlyAdaptiveBannerFormatIsAllowed() {
        val blockedFormats = AdFormat.entries - AdFormat.ADAPTIVE_BANNER
        blockedFormats.forEach { format ->
            assertFalse(
                "Only an adaptive banner is allowed, not $format",
                FreeTierAdPolicy.shouldRequestAd(context(format = format))
            )
        }
    }

    @Test
    fun verifiedPremiumSubscriberNeverReceivesAdRequests() {
        val premium = PremiumMembershipStatus(isPremiumActive = true, purchaseVerified = true)
        assertFalse(FreeTierAdPolicy.shouldRequestAd(context(membership = premium)))
    }

    @Test
    fun verifiedOwnerNeverReceivesAdRequests() {
        val owner = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = true,
            ownerAccessClaimVerified = true
        )
        assertTrue(owner.hasOwnerAccess)
        assertFalse(FreeTierAdPolicy.shouldRequestAd(context(membership = owner)))
    }

    @Test
    fun ownerTeamAccountsNeverReceiveFreeTierAds() {
        val teamMember = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = true,
            ownerTeamAccessClaimVerified = true,
            ownerTeamRole = OwnerTeamRole.SUPPORT_SPECIALIST,
            ownerTeamPermissions = setOf(OwnerTeamPermission.VIEW_DIAGNOSTICS)
        )
        assertTrue(teamMember.hasOwnerTeamAccess)
        assertFalse(FreeTierAdPolicy.shouldRequestAd(context(membership = teamMember)))
    }

    @Test
    fun offlineModeNeverRequestsAds() {
        assertFalse(FreeTierAdPolicy.shouldRequestAd(context(isOnline = false)))
    }

    @Test
    fun missingConsentNeverRequestsAds() {
        assertFalse(FreeTierAdPolicy.shouldRequestAd(context(consentAllowsAdRequests = false)))
    }

    @Test
    fun missingAdMobConfigurationNeverRequestsAds() {
        assertFalse(FreeTierAdPolicy.shouldRequestAd(context(adUnitConfigured = false)))
    }

    @Test
    fun activeAudioPlaybackNeverRequestsAds() {
        assertFalse(FreeTierAdPolicy.shouldRequestAd(context(audioPlaybackActive = true)))
    }

    private fun context(
        placement: AdPlacement = AdPlacement.HOME,
        format: AdFormat = AdFormat.ADAPTIVE_BANNER,
        membership: PremiumMembershipStatus = PremiumMembershipStatus.FREE,
        isOnline: Boolean = true,
        consentAllowsAdRequests: Boolean = true,
        adUnitConfigured: Boolean = true,
        audioPlaybackActive: Boolean = false
    ) = FreeTierAdRequestContext(
        placement = placement,
        format = format,
        membership = membership,
        isOnline = isOnline,
        consentAllowsAdRequests = consentAllowsAdRequests,
        adUnitConfigured = adUnitConfigured,
        audioPlaybackActive = audioPlaybackActive
    )
}
