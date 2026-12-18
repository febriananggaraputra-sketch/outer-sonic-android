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

        // Enter the Studio through the primary navigation, then select the
        // OS ULTRA workspace tab explicitly. This avoids matching the Home
        // quick-link card or attempting to assert a page that was never opened.
        composeRule.onNodeWithText("STUDIO").performClick()
        composeRule.onNodeWithContentDescription("OS ULTRA")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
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
        composeRule.onNodeWithText("Internal Player", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithText("MORE").performClick()
        composeRule.onNodeWithText("Account & Membership").performClick()
        composeRule.onNodeWithText("FREE MEMBERSHIP").assertExists()

        composeRule.onNodeWithText("‹  MORE").performClick()
        composeRule.onNodeWithText("App Settings").assertExists()
    }
}
