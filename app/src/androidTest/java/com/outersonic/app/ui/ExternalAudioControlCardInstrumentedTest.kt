package com.outersonic.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasRole
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.outersonic.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class ExternalAudioControlCardInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homePutsExternalAudioControlsAndExistingStudioFeaturesFirst() {
        composeRule.onNodeWithText("EXTERNAL AUDIO").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Nonaktif").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Start Experimental Global EQ").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Balanced Daily").performScrollTo().assertIsDisplayed()

        listOf(
            "Internal Player",
            "Equalizer",
            "Free Presets",
            "Premium",
            "AI Pickup",
            "OS ULTRA"
        ).forEach { label ->
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }

        composeRule.onNodeWithText("DEVICE CENTER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ABOUT OUTER SONIC").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Equalizer").performScrollTo().performClick()
        composeRule.onAllNodesWithText("SOUND").filterToOne(hasRole(Role.Tab)).assertIsSelected()
        composeRule.onNodeWithText("10-BAND EQUALIZER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("31 Hz equalizer gain").performScrollTo().assertIsDisplayed()
    }
}
