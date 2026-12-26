package com.outersonic.app.ui

import androidx.media3.common.util.UnstableApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.onboarding.FirstRunGuidePreferences
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@UnstableApi
class OuterSonicMoreNavigationInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun markFirstRunGuideCompleteForExistingNavigationJourneys() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        FirstRunGuidePreferences(context).setCompleted(true)
    }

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
        assertTrue(
            "The preset destination should not expose the Player-only tab",
            composeRule.onAllNodesWithContentDescription("PLAYER").fetchSemanticsNodes().isEmpty()
        )

        composeRule.onNodeWithContentDescription("STUDIO").performClick()
        composeRule.onNodeWithContentDescription("PLAYER").assertIsSelected()
    }

    @Test
    fun helpCenterSearchesGuidanceAndCanReplayTheTourFromMore() {
        composeRule.setContent {
            OuterSonicApp()
        }

        composeRule.onNodeWithText("MORE").performClick()
        composeRule.onNodeWithText("Help & Support").performClick()
        composeRule.onNodeWithText("Search Help Center")
            .performScrollTo()
            .performTextInput("Notification Access")

        composeRule.onNodeWithText("Notification Access is optional")
            .performScrollTo()
            .assertIsDisplayed()
        assertTrue(
            "Search should hide unrelated Help Center articles",
            composeRule.onAllNodesWithText("Graphic EQ and Parametric EQ").fetchSemanticsNodes().isEmpty()
        )

        composeRule.onNodeWithText("Replay guided setup")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("Welcome to Outer Sonic").assertIsDisplayed()

        composeRule.onNodeWithText("Next").performClick()
        composeRule.onNodeWithText("Choose an audio output").assertIsDisplayed()
        composeRule.onNodeWithText("Back").performClick()
        composeRule.onNodeWithText("Welcome to Outer Sonic").assertIsDisplayed()
        composeRule.onNodeWithText("Skip setup").performClick()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assert.assertTrue(FirstRunGuidePreferences(context).isComplete())
    }

}
