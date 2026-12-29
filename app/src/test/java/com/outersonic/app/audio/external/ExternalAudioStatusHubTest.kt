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
        ExternalAudioStatusHub.setAppAudioSessionEqualizers(emptyList())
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
        // A late native control-granted callback can make the controller snapshot
        // read CONTROL_ACQUIRED while the user-requested service bypass remains true.
        val bypassIntentWithStaleNativeState = bypassed.copy(
            bypassed = true,
            globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED
            )
        )
        assertTrue(
            shouldResumeGlobalOutputEqualizer(
                bypassIntentWithStaleNativeState,
                controllerAvailable = true,
                globalOutputRequested = true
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
    fun playerSessionAutoAttachRespectsRequestedModeAndStickyBypass() {
        assertTrue(
            shouldAutoAttachPlayerSessionEffect(
                globalOutputRequested = true,
                bypassed = false
            )
        )
        assertFalse(
            shouldAutoAttachPlayerSessionEffect(
                globalOutputRequested = true,
                bypassed = true
            )
        )
        assertFalse(
            shouldAutoAttachPlayerSessionEffect(
                globalOutputRequested = false,
                bypassed = false
            )
        )
    }

    @Test
    fun appAudioSessionBroadcastRequiresAnActiveExternalMediaSession() {
        val spotifyPlaying = ExternalMediaSessionSnapshot(
            "com.spotify.music", "Spotify", ExternalMediaPlaybackState.PLAYING
        )
        assertTrue(
            shouldAttachAppAudioSessionEffect(
                packageName = "com.spotify.music",
                audioSessionId = 42,
                activeMediaSessions = listOf(spotifyPlaying),
                ownPackageName = "com.outersonic.app"
            )
        )
        assertFalse(
            shouldAttachAppAudioSessionEffect(
                packageName = "com.spotify.music",
                audioSessionId = 0,
                activeMediaSessions = listOf(spotifyPlaying),
                ownPackageName = "com.outersonic.app"
            )
        )
        assertFalse(
            shouldAttachAppAudioSessionEffect(
                packageName = "com.spotify.music",
                audioSessionId = 42,
                activeMediaSessions = listOf(
                    spotifyPlaying.copy(playbackState = ExternalMediaPlaybackState.PAUSED)
                ),
                ownPackageName = "com.outersonic.app"
            )
        )
        assertFalse(
            shouldAttachAppAudioSessionEffect(
                packageName = "com.outersonic.app",
                audioSessionId = 42,
                activeMediaSessions = listOf(spotifyPlaying),
                ownPackageName = "com.outersonic.app"
            )
        )
        assertFalse(
            shouldAttachAppAudioSessionEffect(
                packageName = "com.example.unknown",
                audioSessionId = 42,
                activeMediaSessions = listOf(spotifyPlaying),
                ownPackageName = "com.outersonic.app"
            )
        )
    }

    @Test
    fun appSessionEqualizerStatusEnablesOnlyValidBypassAndResumeControls() {
        val attached = ExternalAudioStatusSnapshot(
            serviceRunning = true,
            appAudioSessionEqualizers = listOf(
                AppAudioSessionEqualizerSnapshot(
                    packageName = "com.spotify.music",
                    appLabel = "Spotify",
                    audioSessionId = 42,
                    state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                    presetLabel = "Balanced",
                    bandCount = 5,
                    message = "Android read back EQ bands for Spotify."
                )
            )
        )
        assertEquals(
            "Spotify · session EQ attached · path not measured",
            externalAudioServiceStatusLabel(attached)
        )
        assertTrue(canToggleGlobalOutputEqualizer(attached))
        assertTrue(canBypassGlobalOutputEqualizer(attached, controllerAvailable = true))
        assertFalse(attached.processingPathVerified)

        val bypassed = attached.copy(
            appAudioSessionEqualizers = attached.appAudioSessionEqualizers.map {
                it.copy(state = LegacyGlobalEqualizerState.BYPASSED)
            }
        )
        assertEquals("Spotify · session EQ bypassed", externalAudioServiceStatusLabel(bypassed))
        assertTrue(canToggleGlobalOutputEqualizer(bypassed))
        assertTrue(
            shouldResumeGlobalOutputEqualizer(
                status = bypassed,
                controllerAvailable = true,
                globalOutputRequested = true
            )
        )
    }

    @Test
    fun refusedPlayerSessionDoesNotHideWorkingGlobalControllerStatus() {
        val status = ExternalAudioStatusSnapshot(
            serviceRunning = true,
            globalOutputEqualizer = LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED
            ),
            appAudioSessionEqualizers = listOf(
                AppAudioSessionEqualizerSnapshot(
                    packageName = "com.spotify.music",
                    appLabel = "Spotify",
                    audioSessionId = 42,
                    state = LegacyGlobalEqualizerState.ERROR,
                    message = "Native EQ refused this player session."
                )
            )
        )
        assertEquals(
            "Spotify session EQ unavailable · global control only",
            externalAudioServiceStatusLabel(status)
        )
        assertTrue(canToggleGlobalOutputEqualizer(status))
        assertTrue(canBypassGlobalOutputEqualizer(status, controllerAvailable = true))
        assertFalse(status.processingPathVerified)
    }

    @Test
    fun partialNativeBandReadbackIsDiagnosticAndDoesNotRejectEnabledEffect() {
        val written = listOf<Short>(-600, -300, 0, 150, 300)
        val partiallyReadBack: List<Short?> = listOf(-600, -300, 0, 125, 250)

        assertEquals(3, countMatchingEqualizerBands(written, partiallyReadBack))
        assertEquals(5, countMatchingEqualizerBands(written, written.map { it as Short? }))
        assertEquals(
            LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
            globalEqualizerApplyState(controlOwned = true, enabled = true)
        )
    }

    @Test
    fun nativeEffectStillRequiresOwnedControlAndEnabledState() {
        assertEquals(
            LegacyGlobalEqualizerState.CONTROL_LOST,
            globalEqualizerApplyState(controlOwned = false, enabled = true)
        )
        assertEquals(
            LegacyGlobalEqualizerState.ERROR,
            globalEqualizerApplyState(controlOwned = true, enabled = false)
        )
    }

    @Test
    fun lateControlGrantedCallbackDoesNotClearUserBypass() {
        assertEquals(
            LegacyGlobalEqualizerState.BYPASSED,
            globalEqualizerControlStatusUpdate(
                currentState = LegacyGlobalEqualizerState.BYPASSED,
                controlGranted = true
            )
        )
        assertEquals(
            LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
            globalEqualizerControlStatusUpdate(
                currentState = LegacyGlobalEqualizerState.CONTROL_LOST,
                controlGranted = true
            )
        )
        assertEquals(
            LegacyGlobalEqualizerState.CONTROL_LOST,
            globalEqualizerControlStatusUpdate(
                currentState = LegacyGlobalEqualizerState.BYPASSED,
                controlGranted = false
            )
        )
    }

    @Test
    fun queuingPresetDuringBypassDoesNotFabricateNativeControlRecovery() {
        val controlLost = queueExternalPresetWhileBypassed(
            current = LegacyGlobalEqualizerSnapshot(
                state = LegacyGlobalEqualizerState.CONTROL_LOST,
                presetLabel = "Old preset"
            ),
            presetLabel = "Hip Hop Studio Pro"
        )
        assertEquals(LegacyGlobalEqualizerState.CONTROL_LOST, controlLost.state)
        assertEquals("Hip Hop Studio Pro", controlLost.presetLabel)
        assertTrue(controlLost.message.contains("CONTROL_LOST"))

        val controlled = queueExternalPresetWhileBypassed(
            current = LegacyGlobalEqualizerSnapshot(state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED),
            presetLabel = "Karaoke Studio Pro"
        )
        assertEquals(LegacyGlobalEqualizerState.CONTROL_ACQUIRED, controlled.state)

        val bypassed = queueExternalPresetWhileBypassed(
            current = LegacyGlobalEqualizerSnapshot(state = LegacyGlobalEqualizerState.BYPASSED),
            presetLabel = "Remix Pulse Pro"
        )
        assertEquals(LegacyGlobalEqualizerState.BYPASSED, bypassed.state)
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

    @Test
    fun authenticatedSourceSessionEventIsRecordedAndClearedWhenListenerDisconnects() {
        ExternalAudioStatusHub.setLastAudioEffectSessionEvent(
            origin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
            action = ExternalAudioSessionEventAction.OPEN,
            senderIdentityStatus =
                ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
        )

        assertEquals(
            ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
            ExternalAudioStatusHub.current.sessionEventOrigin
        )
        assertEquals(
            ExternalAudioSessionEventAction.OPEN,
            ExternalAudioStatusHub.current.sessionEventAction
        )
        assertEquals(
            ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER,
            ExternalAudioStatusHub.current.senderIdentityStatus
        )

        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = false)

        assertEquals(
            ExternalAudioSessionEventOrigin.NONE,
            ExternalAudioStatusHub.current.sessionEventOrigin
        )
        assertEquals(
            ExternalAudioSessionEventAction.NONE,
            ExternalAudioStatusHub.current.sessionEventAction
        )
        assertEquals(
            ExternalAudioSenderIdentityStatus.NOT_CHECKED,
            ExternalAudioStatusHub.current.senderIdentityStatus
        )
    }

    @Test
    fun stoppingExternalAudioClearsLastSessionEventEvidence() {
        ExternalAudioStatusHub.setLastAudioEffectSessionEvent(
            origin = ExternalAudioSessionEventOrigin.DIRECT_SOURCE_APP,
            action = ExternalAudioSessionEventAction.OPEN,
            senderIdentityStatus =
                ExternalAudioSenderIdentityStatus.AUTHENTICATED_DIRECT_SENDER
        )

        ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)

        assertEquals(
            ExternalAudioSessionEventOrigin.NONE,
            ExternalAudioStatusHub.current.sessionEventOrigin
        )
        assertEquals(
            ExternalAudioSessionEventAction.NONE,
            ExternalAudioStatusHub.current.sessionEventAction
        )
        assertEquals(
            ExternalAudioSenderIdentityStatus.NOT_CHECKED,
            ExternalAudioStatusHub.current.senderIdentityStatus
        )
    }

}
