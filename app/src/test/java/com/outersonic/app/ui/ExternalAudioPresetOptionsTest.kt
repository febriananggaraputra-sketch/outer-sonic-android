package com.outersonic.app.ui

import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetAvailability
import com.outersonic.app.audio.PresetTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioPresetOptionsTest {
    @Test
    fun releaseFreeMemberSeesOnlySelectableFreePresets() {
        val options = externalAudioPresetOptions(PremiumMembershipStatus.FREE, isDevelopmentBuild = false)
        assertTrue(options.isNotEmpty())
        assertTrue(options.all { it.tier == PresetTier.FREE && it.availability == PresetAvailability.AVAILABLE })
        assertFalse(options.any { it.id == EqualizerPreset.HIP_HOP_STUDIO_PRO.id })
    }

    @Test
    fun debugQaOffersAvailableOsUltraRecipesButNeverPlannedSpatialRecipes() {
        val options = externalAudioPresetOptions(PremiumMembershipStatus.FREE, isDevelopmentBuild = true)
        val ids = options.map { it.id }.toSet()
        assertTrue(EqualizerPreset.HIP_HOP_STUDIO_PRO.id in ids)
        assertTrue(EqualizerPreset.KARAOKE_STUDIO_PRO.id in ids)
        assertTrue(EqualizerPreset.REMIX_PULSE_PRO.id in ids)
        assertFalse(EqualizerPreset.LIVE_STAGE.id in ids)
        assertFalse(EqualizerPreset.CINEMA_SPATIAL.id in ids)
        assertFalse(EqualizerPreset.CUSTOM_SIGNATURE.id in ids)
    }

    @Test
    fun verifiedPremiumCanSelectAvailableOsUltraInRelease() {
        val premium = PremiumMembershipStatus(isPremiumActive = true, purchaseVerified = true)
        val options = externalAudioPresetOptions(premium, isDevelopmentBuild = false)
        assertTrue(options.any { it.id == EqualizerPreset.HIP_HOP_STUDIO_PRO.id })
        assertTrue(options.none { it.availability != PresetAvailability.AVAILABLE })
    }

    @Test
    fun inaccessibleStoredPremiumPresetFallsBackToFreeInRelease() {
        val resolved = resolveExternalAudioPresetId(
            preferredPresetId = EqualizerPreset.HIP_HOP_STUDIO_PRO.id,
            membershipStatus = PremiumMembershipStatus.FREE,
            isDevelopmentBuild = false
        )
        assertEquals(EqualizerPreset.FLAT_REFERENCE.id, resolved)
    }

    @Test
    fun debugQaKeepsSelectedAvailableOsUltraPreset() {
        val resolved = resolveExternalAudioPresetId(
            preferredPresetId = EqualizerPreset.HIP_HOP_STUDIO_PRO.id,
            membershipStatus = PremiumMembershipStatus.FREE,
            isDevelopmentBuild = true
        )
        assertEquals(EqualizerPreset.HIP_HOP_STUDIO_PRO.id, resolved)
    }
}
