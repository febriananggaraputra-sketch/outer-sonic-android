package com.outersonic.app.audio.external

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioStatusHubTest {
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
    fun disconnectingListenerClearsSourceAndNeverVerifiesSignalPath() {
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
        ExternalAudioStatusHub.setMediaSessions(
            listOf(
                ExternalMediaSessionSnapshot(
                    "com.google.android.youtube",
                    "YouTube",
                    ExternalMediaPlaybackState.PLAYING
                )
            ),
            "com.outersonic.app"
        )
        ExternalAudioStatusHub.setMediaListenerState(accessGranted = false, connected = false)
        assertFalse(ExternalAudioStatusHub.current.mediaSessionDetected)
        assertNull(ExternalAudioStatusHub.current.mediaAppLabel)
        assertFalse(ExternalAudioStatusHub.current.processingPathVerified)
    }
}
