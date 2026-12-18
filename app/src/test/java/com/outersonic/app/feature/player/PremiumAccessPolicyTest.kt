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
    fun teamMemberCanAccessOnlyTheOsUltraPermissionGrantedByOwner() {
        val memberWithOsUltra = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = true,
            ownerTeamAccessClaimVerified = true,
            ownerTeamRole = com.outersonic.app.account.OwnerTeamRole.QA_TESTER,
            ownerTeamPermissions = setOf(
                com.outersonic.app.account.OwnerTeamPermission.ACCESS_OS_ULTRA,
                com.outersonic.app.account.OwnerTeamPermission.RUN_AUDIO_QA
            )
        )

        assertTrue(memberWithOsUltra.hasOwnerTeamAccess)
        assertTrue(memberWithOsUltra.canAccessOsUltra)
        assertFalse(memberWithOsUltra.hasOwnerAccess)
        assertFalse(memberWithOsUltra.hasPremiumAccess)
        assertFalse(memberWithOsUltra.canManageOwnerTeam)
        assertTrue(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                memberWithOsUltra
            )
        )
    }

    @Test
    fun teamMemberWithoutOsUltraPermissionCannotApplyPremiumPreset() {
        val limitedMember = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = true,
            ownerTeamAccessClaimVerified = true,
            ownerTeamRole = com.outersonic.app.account.OwnerTeamRole.SUPPORT_SPECIALIST,
            ownerTeamPermissions = setOf(
                com.outersonic.app.account.OwnerTeamPermission.VIEW_DIAGNOSTICS
            )
        )

        assertTrue(limitedMember.hasOwnerTeamAccess)
        assertFalse(limitedMember.canAccessOsUltra)
        assertFalse(limitedMember.canManageOwnerTeam)
        assertFalse(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                limitedMember
            )
        )
        assertTrue(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.BALANCED_DAILY,
                limitedMember
            )
        )
    }

    @Test
    fun teamClaimWithoutVerifiedIdentityDoesNotGrantTeamAccess() {
        val invalidClaim = PremiumMembershipStatus(
            isPremiumActive = false,
            purchaseVerified = false,
            isSignedIn = true,
            accountEmailVerified = false,
            ownerTeamAccessClaimVerified = true,
            ownerTeamRole = com.outersonic.app.account.OwnerTeamRole.QA_TESTER,
            ownerTeamPermissions = setOf(
                com.outersonic.app.account.OwnerTeamPermission.ACCESS_OS_ULTRA
            )
        )

        assertFalse(invalidClaim.hasOwnerTeamAccess)
        assertFalse(invalidClaim.canAccessOsUltra)
        assertFalse(invalidClaim.canManageOwnerTeam)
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
    fun developmentBuildOpensAvailablePremiumPresetsWithoutMembership() {
        assertTrue(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                PremiumMembershipStatus.FREE,
                isDevelopmentBuild = true
            )
        )
    }

    @Test
    fun developmentBuildOpensOsUltraWorkspaceWithoutMembership() {
        assertTrue(
            PremiumAccessPolicy.canAccessWorkspace(
                membership = PremiumMembershipStatus.FREE,
                isDevelopmentBuild = true
            )
        )
    }

    @Test
    fun releaseBuildKeepsOsUltraLockedForFreeAccounts() {
        assertFalse(
            PremiumAccessPolicy.canAccessWorkspace(
                membership = PremiumMembershipStatus.FREE,
                isDevelopmentBuild = false
            )
        )
        assertFalse(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.REMIX_PULSE_PRO,
                PremiumMembershipStatus.FREE,
                isDevelopmentBuild = false
            )
        )
    }

    @Test
    fun developmentBuildDoesNotMakePlannedPresetsSelectable() {
        assertFalse(
            PremiumAccessPolicy.canApply(
                EqualizerPreset.NIGHT_LISTENING,
                PremiumMembershipStatus.FREE,
                isDevelopmentBuild = true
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
