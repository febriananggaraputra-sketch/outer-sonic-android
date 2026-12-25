package com.outersonic.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.outersonic.app.MainActivity
import com.outersonic.app.audio.external.AppAudioSessionEqualizerSnapshot
import com.outersonic.app.audio.external.ExternalAudioStatusHub
import com.outersonic.app.audio.external.LegacyGlobalEqualizerSnapshot
import com.outersonic.app.audio.external.LegacyGlobalEqualizerState
import org.junit.Assert.assertTrue
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.onboarding.FirstRunGuidePreferences
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class ExternalAudioControlCardInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun completeFirstRunGuideBeforeLaunchingMainActivity() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            FirstRunGuidePreferences(context).setCompleted(true)
        }
    }

    @Test
    fun runningStatusOnlyServiceOffersRetryAndDisplaysNativeFailureDetails() {
        val diagnostic = "Test diagnostic: Android did not grant global EQ control."
        composeRule.runOnIdle {
            ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
            ExternalAudioStatusHub.setGlobalOutputEqualizer(
                LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED,
                    message = diagnostic
                )
            )
        }

        try {
            composeRule.onNodeWithText("Retry Global EQ").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Turn Off").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(diagnostic).performScrollTo().assertIsDisplayed()
        } finally {
            composeRule.runOnIdle {
                ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
                ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
            }
        }
    }

    @Test
    fun persistedBypassKeepsResumeVisibleAfterLateNativeControlCallback() {
        composeRule.runOnIdle {
            ExternalAudioStatusHub.setServiceState(running = true, bypassed = true)
            ExternalAudioStatusHub.setGlobalOutputEqualizer(
                LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                    message = "Simulated late native control callback; service bypass remains active."
                )
            )
        }

        try {
            composeRule.onNodeWithText("Resume").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Bypass is active: Free and OS ULTRA presets are queued and will take effect after Resume.")
                .performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Turn Off").performScrollTo().assertIsDisplayed()
        } finally {
            composeRule.runOnIdle {
                ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
                ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
            }
        }
    }

    @Test
    fun externalPresetMenuOffersAvailableOsUltraRecipesInQaBuild() {
        composeRule.onNodeWithText("Balanced Daily").performScrollTo().performClick()
        composeRule.onNodeWithText("OS ULTRA · Hip Hop Studio Pro").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("OS ULTRA · Karaoke Studio Pro").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("OS ULTRA · Remix Pulse Pro").performScrollTo().assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText("OS ULTRA · Live Stage").fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            composeRule.onAllNodesWithText("OS ULTRA · Cinema Spatial").fetchSemanticsNodes().isEmpty()
        )

        composeRule.onNodeWithText("OS ULTRA · Hip Hop Studio Pro")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(
            "OS ULTRA's combined tonal response is mapped to the device's native EQ bands for external apps. Spatial widening/reflection remains exclusive to Internal Player."
        ).performScrollTo().assertIsDisplayed()

        // Restore the default external preset so this test does not leak state
        // into other Home tests.
        composeRule.onNodeWithText("OS ULTRA · Hip Hop Studio Pro")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("Balanced Daily")
            .performScrollTo()
            .performClick()
    }

    @Test
    fun compactHomeKeepsPathStatusVisibleAndRevealsTechnicalDetailsOnDemand() {
        val diagnostic = "Native control detail for compact-card test."
        composeRule.runOnIdle {
            ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
            ExternalAudioStatusHub.setGlobalOutputEqualizer(
                LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                    message = diagnostic
                )
            )
        }

        try {
            composeRule.onNodeWithText(
                "Global EQ control acquired · path not verified"
            ).performScrollTo().assertIsDisplayed()
            assertTrue(
                composeRule.onAllNodesWithText(diagnostic).fetchSemanticsNodes().isEmpty()
            )
            composeRule.onNodeWithTag("outer_sonic_external_audio_details_toggle")
                .performScrollTo().performClick()
            composeRule.onNodeWithText(diagnostic).performScrollTo().assertIsDisplayed()
        } finally {
            composeRule.runOnIdle {
                ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
                ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
            }
        }
    }

    @Test
    fun compactCardKeepsActionableGlobalAndPerSessionDiagnosticsVisible() {
        val globalDiagnostic =
            "Global output EQ control was not acquired; app-session EQ remains separate."
        val sessionDiagnostic =
            "YouTube audio-session EQ control was lost."
        composeRule.runOnIdle {
            ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
            ExternalAudioStatusHub.setAppAudioSessionEqualizers(
                listOf(
                    AppAudioSessionEqualizerSnapshot(
                        packageName = "com.spotify.music",
                        appLabel = "Spotify",
                        audioSessionId = 21,
                        state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                        message = "Spotify session EQ control acquired; audible path is not verified."
                    ),
                    AppAudioSessionEqualizerSnapshot(
                        packageName = "com.google.android.youtube",
                        appLabel = "YouTube",
                        audioSessionId = 22,
                        state = LegacyGlobalEqualizerState.CONTROL_LOST,
                        message = sessionDiagnostic
                    )
                )
            )
            ExternalAudioStatusHub.setGlobalOutputEqualizer(
                LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED,
                    message = globalDiagnostic
                )
            )
        }

        try {
            composeRule.onNodeWithText("Spotify app-session EQ attached")
                .performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(globalDiagnostic)
                .performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(sessionDiagnostic)
                .performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("outer_sonic_external_audio_details_toggle")
                .performScrollTo().assertIsDisplayed()
        } finally {
            composeRule.runOnIdle {
                ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
                ExternalAudioStatusHub.setAppAudioSessionEqualizers(emptyList())
                ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
            }
        }
    }

    @Test
    fun homePutsExternalAudioControlsAndQuickAccessBeforeMediaSessionDetails() {
        composeRule.onNodeWithText("EXTERNAL AUDIO").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Nonaktif").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Start Experimental Global EQ").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Balanced Daily").performScrollTo().assertIsDisplayed()

        listOf(
            "Internal Player",
            "Equalizer",
            "Free Presets",
            "AI Pickup",
            "OS ULTRA"
        ).forEach { label ->
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }

        composeRule.onNodeWithText("Device Center").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ABOUT OUTER SONIC").performScrollTo().assertIsDisplayed()
        val quickAccessTop = composeRule.onNodeWithText("Internal Player", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.top
        val mediaSessionTop = composeRule.onNodeWithText("MEDIA SESSION")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Quick Access should appear before Media Session on Home",
            quickAccessTop < mediaSessionTop
        )

        composeRule.onNodeWithText("Equalizer").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("SOUND").assertIsSelected()
        composeRule.onNodeWithText("10-BAND EQUALIZER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("31 Hz equalizer gain").performScrollTo().assertIsDisplayed()
    }
}
