package com.outersonic.app.ui

import androidx.media3.common.util.UnstableApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

@UnstableApi
class OuterSonicMoreNavigationInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun debugBuildOpensOsUltraWithoutPremiumOrOwnerMembership() {
        composeRule.setContent {
            OuterSonicApp()
        }

        // Quick Access is intentionally near the top of Home. Verify that the
        // shortcut selects the OS ULTRA Studio tab rather than only matching
        // a label elsewhere.
        composeRule.onNodeWithText("OS ULTRA")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithContentDescription("OS ULTRA").assertIsSelected()
        composeRule.onNodeWithText("DEVELOPMENT ACCESS · AUTOMATICALLY OPEN")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun homeKeepsInternalPlayerTitleReadableAndMoreMenuOpensAccount() {
        composeRule.setContent {
            OuterSonicApp()
        }

        // This title was previously clipped with an ellipsis on compact Home cards.
        composeRule.onNodeWithText("Internal Player", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithText("MORE").performClick()
        composeRule.onNodeWithText("Account & Membership").performClick()
        composeRule.onNodeWithText("FREE MEMBERSHIP").assertExists()

        composeRule.onNodeWithText("‹  MORE").performClick()
        composeRule.onNodeWithText("App Settings").assertExists()
    }

    @Test
    fun homeFreePresetsShortcutOpensDedicatedPresetsDestination() {
        composeRule.setContent {
            OuterSonicApp()
        }

        composeRule.onNodeWithText("Free Presets")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithContentDescription("PRESETS").assertIsSelected()
        composeRule.onNodeWithText("FREE SOUND COLLECTION").assertExists()
        composeRule.onNodeWithContentDescription("PLAYER").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("STUDIO").performClick()
        composeRule.onNodeWithContentDescription("PLAYER").assertIsSelected()
    }
}
