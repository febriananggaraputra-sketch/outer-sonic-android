package com.outersonic.app.feature.player

import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.audio.EqualizerPreset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumAccessPolicyTest {
    @Test
    fun freePresetsApplyWithoutMembership() {
        assertTrue(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.BALANCED_DAILY,
                PremiumMembershipStatus.FREE
            )
        )
    }

    @Test
    fun availablePremiumPresetsApplyImmediatelyForVerifiedSubscriber() {
        val subscriber = PremiumMembershipStatus(
            isPremiumActive = true,
            purchaseVerified = true
        )
        assertTrue(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                subscriber
            )
        )
    }

    @Test
    fun localOrUnverifiedPremiumStateNeverUnlocksPresets() {
        val unverified = PremiumMembershipStatus(
            isPremiumActive = true,
            purchaseVerified = false
        )
        assertFalse(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                unverified
            )
        )
        assertFalse(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                PremiumMembershipStatus.FREE
            )
        )
    }

    @Test
    fun verifiedPrimaryOwnerCanApplyPremiumPresetWithoutSubscription() {
        val owner = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = true,
            ownerAccessClaimVerified = true
        )

        assertTrue(owner.hasOwnerAccess)
        assertTrue(owner.hasPremiumAccess)
        assertTrue(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                owner
            )
        )
    }

    @Test
    fun normalAndUnverifiedAccountsNeverReceiveOwnerAccess() {
        val regularUser = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = true,
            ownerAccessClaimVerified = false
        )
        val unverifiedOwnerClaim = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = false,
            ownerAccessClaimVerified = true
        )
        val signedOutOwner = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = false,
            accountEmailVerified = true,
            ownerAccessClaimVerified = true
        )

        assertFalse(regularUser.hasOwnerAccess)
        assertFalse(unverifiedOwnerClaim.hasOwnerAccess)
        assertFalse(signedOutOwner.hasOwnerAccess)
        assertFalse(regularUser.hasPremiumAccess)
    }

    @Test
    fun plannedPremiumPresetsRemainUnavailableEvenForSubscriber() {
        val subscriber = PremiumMembershipStatus(
            isPremiumActive = true,
            purchaseVerified = true
        )
        assertFalse(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.NIGHT_LISTENING,
                subscriber
            )
        )
    }
}
