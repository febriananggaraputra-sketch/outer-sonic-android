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
