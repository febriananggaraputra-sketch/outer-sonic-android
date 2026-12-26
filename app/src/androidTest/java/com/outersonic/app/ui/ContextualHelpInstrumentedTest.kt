package com.outersonic.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.MainActivity
import com.outersonic.app.onboarding.FirstRunGuidePreferences
import org.junit.BeforeClass
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContextualHelpInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun externalAudioHelpExplainsItsExperimentalAndUnverifiedBoundaries() {
        composeRule.onNodeWithTag("contextual_help_external_audio")
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithText("External Audio").assertIsDisplayed()
        composeRule.onNodeWithText(
            "A running service or acquired native effect control does not prove that an external app's audio is being processed.",
            substring = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Got it").performClick()
        assertTrue(
            "Closing the contextual help should dismiss the dialog",
            composeRule.onAllNodesWithText("External Audio").fetchSemanticsNodes().isEmpty()
        )
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun completeFirstRunGuideBeforeLaunchingMainActivity() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            FirstRunGuidePreferences(context).setCompleted(true)
        }
    }
}
