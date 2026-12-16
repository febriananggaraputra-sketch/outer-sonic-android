package com.outersonic.app.ui

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
    fun homeShowsServiceAndTruthfulProcessingBoundary() {
        composeRule.onNodeWithText("EXTERNAL AUDIO CONTROL").assertExists()
        composeRule.onNodeWithText("Signal path: Not verified").assertExists()
        composeRule.onNodeWithText("Start status service").assertExists()
    }
}
