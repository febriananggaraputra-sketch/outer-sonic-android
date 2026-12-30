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
        ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = false, connected = false)
        ExternalAudioStatusHub.setAppAudioSessionEqualizers(emptyList())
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

    @Test
    fun readOnlyInsertEqualizerInventoryDoesNotUpgradeSignalPathVerification() {
        val inventory = SystemAudioEffectInventory.fromDescriptors(
            listOf(
                PlatformAudioEffectDescriptor(
                    type = PlatformAudioEffectType.EQUALIZER,
                    typeUuid = "type-eq",
                    implementationUuid = "impl-eq",
                    connectionMode = PlatformAudioEffectConnectionMode.INSERT,
                    name = "Platform Equalizer",
                    implementor = "Test OEM"
                )
            )
        )

        composeRule.setContent {
            MaterialTheme {
                ExternalAudioCompatibilityStatusCard(inventory = inventory)
            }
        }

        composeRule.onNodeWithText("Signal path · Not verified").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Android advertises an insert Equalizer; third-party session access and signal processing are not verified."
        ).assertIsDisplayed()
    }

    @Test
    fun authenticatedSessionEventIsShownWithoutClaimingSignalPathVerification() {
        ExternalAudioStatusHub.setLastAudioEffectSessionEvent(
            origin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
            action = ExternalAudioSessionEventAction.OPEN,
            senderIdentityStatus =
                ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
        )

        composeRule.setContent {
            MaterialTheme {
                ExternalAudioCompatibilityStatusCard()
            }
        }

        composeRule.onNodeWithText(
            "Last session event: OPEN · direct sender authenticated by Android. Effect attachment and signal processing are not verified."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Signal path · Not verified").assertIsDisplayed()
    }

}
