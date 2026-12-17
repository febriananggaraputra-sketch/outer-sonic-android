package com.outersonic.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
    fun homeShowsGlobalOutputExperimentAndTruthfulProcessingBoundary() {
        composeRule.onNodeWithText("EXTERNAL AUDIO CONTROL").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Signal path: Not verified").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "Media app: Media detection disabled · enable Notification Access"
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Enable media-app detection").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Try Experimental Global Output EQ").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Test preset: Balanced Daily").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Start status service only").performScrollTo().assertIsDisplayed()
    }
}
