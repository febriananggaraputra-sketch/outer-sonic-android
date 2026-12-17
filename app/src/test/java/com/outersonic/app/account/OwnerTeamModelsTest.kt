package com.outersonic.app.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerTeamModelsTest {
    @Test
    fun inviteRequestRequiresValidEmailAndAtLeastOnePermission() {
        val valid = OwnerTeamInviteRequest(
            email = "audio.engineer@example.com",
            role = OwnerTeamRole.AUDIO_ENGINEER,
            permissions = OwnerTeamRole.AUDIO_ENGINEER.defaultPermissions
        )
        val emptyPermissions = OwnerTeamInviteRequest(
            email = "audio.engineer@example.com",
            role = OwnerTeamRole.CUSTOM,
            permissions = emptySet()
        )
        val malformedEmail = OwnerTeamInviteRequest(
            email = "not-an-email",
            role = OwnerTeamRole.QA_TESTER,
            permissions = OwnerTeamRole.QA_TESTER.defaultPermissions
        )

        assertTrue(valid.isValid)
        assertFalse(emptyPermissions.isValid)
        assertFalse(malformedEmail.isValid)
    }

    @Test
    fun roleTemplatesContainOnlyScopedCapabilities() {
        assertEquals(
            setOf(
                OwnerTeamPermission.ACCESS_OS_ULTRA,
                OwnerTeamPermission.EDIT_DRAFT_PRESETS,
                OwnerTeamPermission.RUN_AUDIO_QA,
                OwnerTeamPermission.VIEW_DIAGNOSTICS
            ),
            OwnerTeamRole.AUDIO_ENGINEER.defaultPermissions
        )
        assertTrue(OwnerTeamRole.CUSTOM.defaultPermissions.isEmpty())

        // Team permission definitions deliberately do not include management
        // of members, Owner identity, Owner claims, or billing.
        assertEquals(5, OwnerTeamPermission.entries.size)
    }
}
