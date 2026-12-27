package com.outersonic.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.outersonic.app.audio.external.ExternalAudioStatusHub
import com.outersonic.app.audio.external.ExternalMediaPlaybackState
import com.outersonic.app.audio.external.ExternalMediaSessionSnapshot
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class ExternalMediaSessionStatusCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun resetStatus() {
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = false,
            connected = false
        )
        ExternalAudioStatusHub.setMediaSessions(emptyList(), OWN_PACKAGE)
    }

    @Test
    fun requestsOptionalNotificationAccessWithoutClaimingDspIsActive() {
        val openedSettings = AtomicBoolean(false)
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(
                    onOpenSettings = { openedSettings.set(true) }
                )
            }
        }

        composeRule.onNodeWithText(
            "Media detection disabled · enable Notification Access"
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Enable media-app detection").performClick()
        composeRule.onNodeWithText("Media-session detection only reports app identity and playback state. It does not verify that third-party audio passes through Outer Sonic DSP.").assertIsDisplayed()
        assertTrue(openedSettings.get())
    }

    @Test
    fun explainsWhenNotificationListenerIsDisconnected() {
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = false
        )
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(onOpenSettings = {})
            }
        }

        composeRule.onNodeWithText(
            "Notification Access enabled · media listener is not connected"
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Open media detection settings").assertIsDisplayed()
        composeRule.onNodeWithText("Media-session detection only reports app identity and playback state. It does not verify that third-party audio passes through Outer Sonic DSP.").assertIsDisplayed()
    }

    @Test
    fun displaysExternalAppAndPlaybackStateWithoutClaimingSignalProcessing() {
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = true
        )
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    packageName = "com.spotify.music",
                    appLabel = "Spotify",
                    playbackState = ExternalMediaPlaybackState.PLAYING
                )
            ),
            OWN_PACKAGE
        )
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(onOpenSettings = {})
            }
        }

        composeRule.onNodeWithText("Media session detected").assertIsDisplayed()
        composeRule.onNodeWithText("Spotify · Playing").assertIsDisplayed()
        composeRule.onNodeWithText("Media-session detection only reports app identity and playback state. It does not verify that third-party audio passes through Outer Sonic DSP.").assertIsDisplayed()
    }

    @Test
    fun displaysSeveralExternalSessionsAndSummarizesAdditionalSources() {
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = true
        )
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PLAYING
                ),
                ExternalMediaSessionSnapshot(
                    "com.google.android.youtube", "YouTube", ExternalMediaPlaybackState.PAUSED
                ),
                ExternalMediaSessionSnapshot(
                    "org.videolan.vlc", "VLC", ExternalMediaPlaybackState.BUFFERING
                ),
                ExternalMediaSessionSnapshot(
                    "deezer.android.app", "Deezer", ExternalMediaPlaybackState.PLAYING
                ),
                ExternalMediaSessionSnapshot(
                    "com.amazon.mp3", "Amazon Music", ExternalMediaPlaybackState.PAUSED
                )
            ),
            OWN_PACKAGE
        )
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(onOpenSettings = {})
            }
        }

        composeRule.onNodeWithText("Spotify · Playing").assertIsDisplayed()
        composeRule.onNodeWithText("YouTube · Paused").assertIsDisplayed()
        composeRule.onNodeWithText("VLC · Buffering").assertIsDisplayed()
        composeRule.onNodeWithText("+2 additional media sessions").assertIsDisplayed()
        assertTrue(
            "Deezer should be summarized, not displayed as a fourth source",
            composeRule.onAllNodesWithText("Deezer · Playing").fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Amazon Music should be summarized, not displayed as a fifth source",
            composeRule.onAllNodesWithText("Amazon Music · Paused").fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithText(
            "Media-session detection only reports app identity and playback state. It does not verify that third-party audio passes through Outer Sonic DSP."
        ).assertIsDisplayed()
    }

    @Test
    fun displaysMediaSessionWhenTheApplicationLabelIsUnavailable() {
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = true
        )
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    packageName = "com.example.player",
                    appLabel = "",
                    playbackState = ExternalMediaPlaybackState.PAUSED
                )
            ),
            OWN_PACKAGE
        )
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(onOpenSettings = {})
            }
        }

        composeRule.onNodeWithText(
            "Media session detected · app name unavailable"
        ).assertIsDisplayed()
    }

    @Test
    fun keepsInternalPlayerSeparateFromThirdPartyMedia() {
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = true
        )
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    packageName = OWN_PACKAGE,
                    appLabel = "Outer Sonic",
                    playbackState = ExternalMediaPlaybackState.PLAYING
                )
            ),
            OWN_PACKAGE
        )
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(onOpenSettings = {})
            }
        }

        composeRule.onNodeWithText("Outer Sonic Internal Player · Playing").assertIsDisplayed()
        composeRule.onNodeWithText("Media-session detection only reports app identity and playback state. It does not verify that third-party audio passes through Outer Sonic DSP.").assertIsDisplayed()
    }

    @Test
    fun reportsNoActiveMediaSessionWhenListenerIsConnectedButNoSessionIsExposed() {
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = true
        )
        ExternalAudioStatusHub.setMediaSessions(emptyList(), OWN_PACKAGE)
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(onOpenSettings = {})
            }
        }

        composeRule.onNodeWithText("No active media session detected").assertIsDisplayed()
    }

    @Test
    fun compactModeKeepsPathWarningAndOptionalAccessActionVisibleUntilExpanded() {
        composeRule.setContent {
            MaterialTheme {
                ExternalMediaSessionStatusCard(
                    onOpenSettings = {},
                    compact = true
                )
            }
        }

        composeRule.onNodeWithText(
            "Media detection disabled · enable Notification Access"
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Enable media-app detection").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Detection reports app/playback metadata only · DSP path not verified."
        ).assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText(
                "Media-session detection only reports app identity and playback state. It does not verify that third-party audio passes through Outer Sonic DSP."
            ).fetchSemanticsNodes().isEmpty()
        )

        composeRule.onNodeWithText("More details").performClick()
        composeRule.onNodeWithText(
            "Media-session detection only reports app identity and playback state. It does not verify that third-party audio passes through Outer Sonic DSP."
        ).assertIsDisplayed()
    }

    private companion object {
        const val OWN_PACKAGE = "com.outersonic.app"
    }
}
