package com.outersonic.app.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.MainActivity
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirstRunGuideInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun firstLaunchShowsSkippableGuideWithoutRequestingPermissions() {
        composeRule.onNodeWithText("Welcome to Outer Sonic").assertIsDisplayed()
        composeRule.onNodeWithText("No permission is requested by this tour.").assertIsDisplayed()

        composeRule.onNodeWithText("Next").performClick()
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose an audio output").assertIsDisplayed()

        composeRule.onNodeWithText("Back").performClick()
        composeRule.onNodeWithText("Welcome to Outer Sonic").assertIsDisplayed()

        // Verify that the guide distinguishes Android's output inventory from the
        // active AudioTrack route and explains the Android 13 notification behavior.
        repeat(6) {
            composeRule.onNodeWithText("Next").performClick()
        }
        composeRule.onNodeWithText("Use AI Pickup recommendations").assertIsDisplayed()
        composeRule.onNodeWithText(
            "AI Pickup starts with the output endpoints Android reports.",
            substring = true
        ).assertExists()

        composeRule.onNodeWithText("Next").performClick()
        composeRule.onNodeWithText("Understand media detection and permissions").assertIsDisplayed()
        composeRule.onNodeWithText(
            "POST_NOTIFICATIONS is not required to start a foreground service.",
            substring = true
        ).assertExists()

        composeRule.onNodeWithText("Skip setup").performClick()
        composeRule.waitForIdle()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(
            "Skipping the guide should persist completion",
            FirstRunGuidePreferences(context).isComplete()
        )
        assertTrue(
            "The guide should close after Skip",
            composeRule.onAllNodesWithText("Welcome to Outer Sonic").fetchSemanticsNodes().isEmpty()
        )
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun resetGuideBeforeLaunchingMainActivity() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            FirstRunGuidePreferences(context).setCompleted(false)
        }
    }
}
