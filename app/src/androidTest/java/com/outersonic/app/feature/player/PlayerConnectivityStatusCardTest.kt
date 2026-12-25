package com.outersonic.app.feature.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertDoesNotExist
import org.junit.Assert.assertEquals
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayerConnectivityStatusCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun offlineStatusExplainsThatLocalFilesAndPresetsRemainAvailable() {
        composeRule.setContent {
            MaterialTheme {
                PlayerConnectivityStatusCard(PlayerConnectivityState.OFFLINE)
            }
        }

        composeRule.onNodeWithText("OFFLINE").assertIsDisplayed()
        composeRule.onNodeWithText(
            "On-device files and local presets remain available. Online streams and some cloud-backed files require internet."
        ).assertIsDisplayed()
    }

    @Test
    fun onlineStatusDoesNotGuaranteeThatARemoteUrlWillWork() {
        composeRule.setContent {
            MaterialTheme {
                PlayerConnectivityStatusCard(PlayerConnectivityState.ONLINE)
            }
        }

        composeRule.onNodeWithText("ONLINE").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Android has verified internet access. Compatible online streams may work; server and media URL availability are checked during playback."
        ).assertIsDisplayed()
    }

    @Test
    fun unvalidatedNetworkIsShownAsLimitedRatherThanOnline() {
        composeRule.setContent {
            MaterialTheme {
                PlayerConnectivityStatusCard(PlayerConnectivityState.LIMITED)
            }
        }

        composeRule.onNodeWithText("LIMITED").assertIsDisplayed()
        composeRule.onNodeWithText(
            "A network is present, but Android has not verified internet access. Online playback may fail."
        ).assertIsDisplayed()
    }

    @Test
    fun retryablePlaybackErrorDisplaysButtonAndInvokesExplicitRetry() {
        var retryCount = 0
        composeRule.setContent {
            MaterialTheme {
                PlaybackErrorCard(
                    message = "The online stream could not connect.",
                    canRetry = true,
                    retryEnabled = true,
                    onRetry = { retryCount += 1 }
                )
            }
        }

        composeRule.onNodeWithText("Retry playback").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, retryCount) }
    }

    @Test
    fun nonRetryablePlaybackErrorDoesNotDisplayRetryButton() {
        composeRule.setContent {
            MaterialTheme {
                PlaybackErrorCard(
                    message = "ERROR_CODE_IO_FILE_NOT_FOUND",
                    canRetry = false,
                    retryEnabled = true,
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithText("Playback error: ERROR_CODE_IO_FILE_NOT_FOUND").assertIsDisplayed()
        composeRule.onNodeWithText("Retry playback").assertDoesNotExist()
    }
}
