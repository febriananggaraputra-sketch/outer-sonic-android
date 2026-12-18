package com.outersonic.app.audio.external

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.outersonic.app.audio.external.ExternalAudioCompatibilityStatusCard
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ExternalAudioCompatibilityStatusCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun resetStatus() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = false, connected = false)
        ExternalAudioStatusHub.setMediaSessions(emptyList(), OWN_PACKAGE)
        ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
    }

    @Test
    fun reportsAccessRequiredAndGlobalEqNotAttemptedAsSeparateStates() {
        composeRule.setContent {
            MaterialTheme {
                ExternalAudioCompatibilityStatusCard()
            }
        }

        composeRule.onNodeWithText("Notification Access not enabled").assertIsDisplayed()
        composeRule.onNodeWithText("Not attempted").assertIsDisplayed()
        composeRule.onNodeWithText(
            "These are separate signals. A detected media session or acquired effect control does not prove that Spotify, YouTube, or other third-party audio is processed by Outer Sonic. Available output endpoints do not confirm the active playback route. Internal Player DSP is a separate path."
        ).assertIsDisplayed()
    }

    @Test
    fun reportsDetectedSessionsWithoutTreatingGlobalEffectControlAsSignalPathProof() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    "com.spotify.music",
                    "Spotify",
                    ExternalMediaPlaybackState.PLAYING
                ),
                ExternalMediaSessionSnapshot(
                    "com.google.android.youtube",
                    "YouTube",
                    ExternalMediaPlaybackState.PAUSED
                )
            ),
            OWN_PACKAGE
        )
        ExternalAudioStatusHub.setGlobalOutputEqualizer(
            LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                bandCount = 5,
                message = "Controller has control; signal path is not verified."
            )
        )

        composeRule.setContent {
            MaterialTheme {
                ExternalAudioCompatibilityStatusCard()
            }
        }

        composeRule.onNodeWithText("2 external media sessions reported by Android")
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            "Control acquired · signal path not verified"
        ).assertIsDisplayed()
    }

    @Test
    fun reportsListenerDisconnectedAndUnsupportedGlobalEqIndependently() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = false)
        ExternalAudioStatusHub.setGlobalOutputEqualizer(
            LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.UNSUPPORTED,
                message = "Unsupported"
            )
        )

        composeRule.setContent {
            MaterialTheme {
                ExternalAudioCompatibilityStatusCard()
            }
        }

        composeRule.onNodeWithText("Media listener disconnected").assertIsDisplayed()
        composeRule.onNodeWithText("Unsupported by this audio stack").assertIsDisplayed()
    }

    @Test
    fun reportsBypassedGlobalOutputEqWithoutClaimingThirdPartyProcessing() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setGlobalOutputEqualizer(
            LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.BYPASSED,
                message = "Original native levels restored."
            )
        )

        composeRule.setContent {
            MaterialTheme {
                ExternalAudioCompatibilityStatusCard()
            }
        }

        composeRule.onNodeWithText("No external media sessions exposed").assertIsDisplayed()
        composeRule.onNodeWithText("Bypassed").assertIsDisplayed()
    }

    private companion object {
        const val OWN_PACKAGE = "com.outersonic.app"
    }
}
