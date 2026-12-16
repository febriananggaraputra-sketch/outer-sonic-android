package com.outersonic.app.feature.player

import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetAvailability
import com.outersonic.app.audio.PresetTier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumPreviewTestAccessTest {
    private val availablePremium = EqualizerPreset.entries.first {
        it.tier == PresetTier.PREMIUM && it.availability == PresetAvailability.AVAILABLE
    }
    private val plannedPremium = EqualizerPreset.entries.first {
        it.tier == PresetTier.PREMIUM && it.availability == PresetAvailability.PLANNED
    }
    private val personalOnlyPremium = EqualizerPreset.entries.first {
        it.tier == PresetTier.PREMIUM && it.availability == PresetAvailability.PERSONAL_ONLY
    }
    private val availableFree = EqualizerPreset.entries.first { it.isSelectable }

    @Test
    fun premiumRequiresDebugBuildAndExplicitQaSwitch() {
        assertFalse(PremiumPreviewTestAccess.canApply(availablePremium, isDebugBuild = false, testModeEnabled = true))
        assertFalse(PremiumPreviewTestAccess.canApply(availablePremium, isDebugBuild = true, testModeEnabled = false))
        assertTrue(PremiumPreviewTestAccess.canApply(availablePremium, isDebugBuild = true, testModeEnabled = true))
    }

    @Test
    fun hipHopStudioProRequiresDebugBuildAndExplicitQaSwitch() {
        val preset = EqualizerPreset.HIP_HOP_STUDIO_PRO
        assertFalse(PremiumPreviewTestAccess.canApply(preset, isDebugBuild = false, testModeEnabled = true))
        assertFalse(PremiumPreviewTestAccess.canApply(preset, isDebugBuild = true, testModeEnabled = false))
        assertTrue(PremiumPreviewTestAccess.canApply(preset, isDebugBuild = true, testModeEnabled = true))
    }

    @Test
    fun plannedAndPersonalOnlyPremiumEntriesRemainUnavailableInQaMode() {
        assertFalse(PremiumPreviewTestAccess.canApply(plannedPremium, isDebugBuild = true, testModeEnabled = true))
        assertFalse(PremiumPreviewTestAccess.canApply(personalOnlyPremium, isDebugBuild = true, testModeEnabled = true))
    }

    @Test
    fun availableFreeEntriesRemainSelectableWithoutQaMode() {
        assertTrue(PremiumPreviewTestAccess.canApply(availableFree, isDebugBuild = false, testModeEnabled = false))
    }
}
