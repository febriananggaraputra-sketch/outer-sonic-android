package com.outersonic.app.audio.external

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ExternalAudioStatusHubTest {
    @Before
    fun resetSharedStatusBeforeEachTest() {
        ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = false, connected = false)
        ExternalAudioStatusHub.setMediaSessions(emptyList(), "com.outersonic.app")
        ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
    }

    @Test
    fun staleBypassRequiresRunningServiceAndOwnedGlobalEqController() {
        val statusOnly = ExternalAudioStatusSnapshot(serviceRunning = true)
        assertFalse(canBypassGlobalOutputEqualizer(statusOnly, controllerAvailable = false))

        val controlled = statusOnly.copy(
            globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED
            )
        )
        assertFalse(canBypassGlobalOutputEqualizer(controlled, controllerAvailable = false))
        assertTrue(canBypassGlobalOutputEqualizer(controlled, controllerAvailable = true))
        assertFalse(
            canBypassGlobalOutputEqualizer(
                controlled.copy(serviceRunning = false),
                controllerAvailable = true
            )
        )
    }

    @Test
    fun staleResumeRequiresPersistedBypassedExperimentOrController() {
        val statusOnly = ExternalAudioStatusSnapshot(serviceRunning = true)
        assertFalse(
            shouldResumeGlobalOutputEqualizer(
                statusOnly,
                controllerAvailable = false,
                globalOutputRequested = false
            )
        )

        val bypassed = statusOnly.copy(
            globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.BYPASSED
            )
        )
        assertFalse(
            shouldResumeGlobalOutputEqualizer(
                bypassed,
                controllerAvailable = false,
                globalOutputRequested = false
            )
        )
        assertTrue(
            shouldResumeGlobalOutputEqualizer(
                bypassed,
                controllerAvailable = false,
                globalOutputRequested = true
            )
        )
        assertTrue(
            shouldResumeGlobalOutputEqualizer(
                bypassed,
                controllerAvailable = true,
                globalOutputRequested = false
            )
        )
        assertFalse(
            shouldResumeGlobalOutputEqualizer(
                bypassed.copy(serviceRunning = false),
                controllerAvailable = true,
                globalOutputRequested = true
            )
        )
    }

    @Test
    fun externalServiceStatusDoesNotTreatServiceLivenessAsActiveDsp() {
        val statusOnly = ExternalAudioStatusSnapshot(serviceRunning = true)

        assertEquals("Status only · DSP unverified", externalAudioServiceStatusLabel(statusOnly))
        assertFalse(canToggleGlobalOutputEqualizer(statusOnly))
    }

    @Test
    fun externalServiceStatusSeparatesNativeControlFromSignalPathVerification() {
        val controlled = ExternalAudioStatusSnapshot(
            serviceRunning = true,
            globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED
            )
        )
        assertEquals("Control only · path unverified", externalAudioServiceStatusLabel(controlled))
        assertTrue(canToggleGlobalOutputEqualizer(controlled))

        val bypassed = controlled.copy(
            bypassed = true,
            globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.BYPASSED
            )
        )
        assertEquals("Bypassed · path unverified", externalAudioServiceStatusLabel(bypassed))
        assertTrue(canToggleGlobalOutputEqualizer(bypassed))
        assertFalse(bypassed.processingPathVerified)
    }

    @Test
    fun externalServiceStatusDoesNotOfferEffectToggleForUnavailableOrLostControl() {
        val unavailableStates = listOf(
            LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED,
            LegacyGlobalEqualizerState.CONTROL_LOST,
            LegacyGlobalEqualizerState.UNSUPPORTED,
            LegacyGlobalEqualizerState.ERROR,
            LegacyGlobalEqualizerState.CLOSED,
            LegacyGlobalEqualizerState.NOT_ATTEMPTED
        )

        unavailableStates.forEach { state ->
            val status = ExternalAudioStatusSnapshot(
                serviceRunning = true,
                globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(state = state)
            )
            assertFalse("Unexpected toggle for $state", canToggleGlobalOutputEqualizer(status))
            assertFalse("Signal path must remain unverified for $state", status.processingPathVerified)
        }
    }

    @Test
    fun mediaDetectionSummaryExplainsEachUnavailableState() {
        assertEquals(
            ExternalMediaDetectionState.ACCESS_REQUIRED,
            summarizeExternalMediaDetection(ExternalAudioStatusHub.current).state
        )
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = false)
        assertEquals(
            ExternalMediaDetectionState.LISTENER_DISCONNECTED,
            summarizeExternalMediaDetection(ExternalAudioStatusHub.current).state
        )
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setMediaSessions(emptyList(), "com.outersonic.app")
        assertEquals(
            ExternalMediaDetectionState.NO_ACTIVE_MEDIA_SESSION,
            summarizeExternalMediaDetection(ExternalAudioStatusHub.current).state
        )
    }

    @Test
    fun mediaDetectionSummaryIdentifiesExternalAppAndPlaybackState() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setMediaSessions(
            listOf(ExternalMediaSessionSnapshot(
                "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PLAYING
            )),
            "com.outersonic.app"
        )
        val summary = summarizeExternalMediaDetection(ExternalAudioStatusHub.current)
        assertEquals(ExternalMediaDetectionState.SOURCE_AVAILABLE, summary.state)
        assertEquals("Spotify", summary.appLabel)
        assertEquals(ExternalMediaPlaybackState.PLAYING, summary.playbackState)
        assertFalse(ExternalAudioStatusHub.current.processingPathVerified)
    }

    @Test
    fun mediaDetectionSummaryKeepsInternalPlayerSeparateFromExternalApps() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setMediaSessions(
            listOf(ExternalMediaSessionSnapshot(
                "com.outersonic.app", "Outer Sonic", ExternalMediaPlaybackState.PLAYING
            )),
            "com.outersonic.app"
        )
        assertEquals(
            ExternalMediaDetectionState.INTERNAL_PLAYER_ONLY,
            summarizeExternalMediaDetection(ExternalAudioStatusHub.current).state
        )
    }

    @Test
    fun playbackStatesMapToClearUiLabels() {
        assertEquals(ExternalMediaPlaybackState.PLAYING, mapExternalPlaybackState(PlaybackState.STATE_PLAYING))
        assertEquals(ExternalMediaPlaybackState.BUFFERING, mapExternalPlaybackState(PlaybackState.STATE_BUFFERING))
        assertEquals(ExternalMediaPlaybackState.CONNECTING, mapExternalPlaybackState(PlaybackState.STATE_CONNECTING))
        assertEquals(ExternalMediaPlaybackState.PAUSED, mapExternalPlaybackState(PlaybackState.STATE_PAUSED))
        assertEquals(ExternalMediaPlaybackState.STOPPED, mapExternalPlaybackState(PlaybackState.STATE_STOPPED))
        assertEquals(ExternalMediaPlaybackState.ERROR, mapExternalPlaybackState(PlaybackState.STATE_ERROR))
        assertEquals(ExternalMediaPlaybackState.UNKNOWN, mapExternalPlaybackState(null))
    }

    @Test
    fun primarySessionPrefersPlayingSessionInPlatformPriorityOrder() {
        val paused = ExternalMediaSessionSnapshot(
            "com.example.paused", "Paused app", ExternalMediaPlaybackState.PAUSED
        )
        val playing = ExternalMediaSessionSnapshot(
            "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PLAYING
        )
        assertEquals(playing, selectPrimaryExternalMediaSession(listOf(paused, playing)))
    }

    @Test
    fun primarySessionFallsBackToPausedWhenNothingIsPlaying() {
        val paused = ExternalMediaSessionSnapshot(
            "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PAUSED
        )
        assertEquals(paused, selectPrimaryExternalMediaSession(listOf(paused)))
        assertNull(selectPrimaryExternalMediaSession(emptyList()))
    }

    @Test
    fun internalPlayerIsReportedSeparatelyFromThirdPartyPrimarySession() {
        val sessions = listOf(
            ExternalMediaSessionSnapshot(
                "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PLAYING
            ),
            ExternalMediaSessionSnapshot(
                "com.outersonic.app", "Outer Sonic", ExternalMediaPlaybackState.PLAYING
            )
        )
        ExternalAudioStatusHub.setMediaSessions(sessions, "com.outersonic.app")
        assertEquals("Spotify", ExternalAudioStatusHub.current.mediaAppLabel)
        assertTrue(ExternalAudioStatusHub.current.internalPlayerActive)
        assertFalse(ExternalAudioStatusHub.current.processingPathVerified)
    }

    @Test
    fun keepsAllExternalSessionsInspectableInPlatformOrderAndFiltersInternalPlayer() {
        val spotify = ExternalMediaSessionSnapshot(
            "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PLAYING
        )
        val youtube = ExternalMediaSessionSnapshot(
            "com.google.android.youtube", "YouTube", ExternalMediaPlaybackState.PAUSED
        )
        val internal = ExternalMediaSessionSnapshot(
            "com.outersonic.app", "Outer Sonic", ExternalMediaPlaybackState.PLAYING
        )
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)

        ExternalAudioStatusHub.setMediaSessions(
            listOf(spotify, youtube, internal),
            "com.outersonic.app"
        )

        assertEquals(listOf(spotify, youtube), ExternalAudioStatusHub.current.externalMediaSessions)
        assertEquals("Spotify", ExternalAudioStatusHub.current.mediaAppLabel)
        assertTrue(ExternalAudioStatusHub.current.internalPlayerActive)
        assertFalse(ExternalAudioStatusHub.current.processingPathVerified)
    }

    @Test
    fun internalPlayerOnlySessionIsNotReportedAsExternalMediaSource() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    "com.outersonic.app", "Outer Sonic", ExternalMediaPlaybackState.PLAYING
                )
            ),
            "com.outersonic.app"
        )
        assertFalse(ExternalAudioStatusHub.current.mediaSessionDetected)
        assertNull(ExternalAudioStatusHub.current.mediaAppLabel)
        assertNull(ExternalAudioStatusHub.current.mediaAppPackage)
        assertTrue(ExternalAudioStatusHub.current.internalPlayerActive)
    }

    @Test
    fun observerReceivesMediaSessionUpdatesForNotificationRefresh() {
        val observed = mutableListOf<ExternalAudioStatusSnapshot>()
        val observation = ExternalAudioStatusHub.observe { observed += it }
        try {
            ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
            ExternalAudioStatusHub.setMediaSessions(
                listOf(
                    ExternalMediaSessionSnapshot(
                        "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PLAYING
                    )
                ),
                "com.outersonic.app"
            )
            assertTrue(observed.any {
                it.mediaAppLabel == "Spotify" && it.playbackState == ExternalMediaPlaybackState.PLAYING
            })
        } finally {
            observation.close()
            ExternalAudioStatusHub.setMediaListenerState(accessGranted = false, connected = false)
            ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
        }
    }

    @Test
    fun disconnectingListenerClearsSourceAndNeverVerifiesSignalPath() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    "com.google.android.youtube", "YouTube", ExternalMediaPlaybackState.PLAYING
                )
            ),
            "com.outersonic.app"
        )
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = false, connected = false)
        assertFalse(ExternalAudioStatusHub.current.mediaSessionDetected)
        assertNull(ExternalAudioStatusHub.current.mediaAppLabel)
        assertTrue(ExternalAudioStatusHub.current.externalMediaSessions.isEmpty())
        assertFalse(ExternalAudioStatusHub.current.processingPathVerified)
    }
}
