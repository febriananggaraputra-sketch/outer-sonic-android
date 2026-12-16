package com.outersonic.app.audio.external

import android.media.session.PlaybackState
import java.util.concurrent.CopyOnWriteArraySet

enum class ExternalMediaPlaybackState(val displayLabel: String) {
    PLAYING("Playing"),
    BUFFERING("Buffering"),
    CONNECTING("Connecting"),
    PAUSED("Paused"),
    STOPPED("Stopped"),
    ERROR("Error"),
    UNKNOWN("Unknown")
}

data class ExternalMediaSessionSnapshot(
    val packageName: String,
    val appLabel: String,
    val playbackState: ExternalMediaPlaybackState
) {
    val isActive: Boolean
        get() = playbackState == ExternalMediaPlaybackState.PLAYING ||
            playbackState == ExternalMediaPlaybackState.BUFFERING ||
            playbackState == ExternalMediaPlaybackState.CONNECTING
}

data class ExternalAudioStatusSnapshot(
    val serviceRunning: Boolean = false,
    val bypassed: Boolean = false,
    val notificationListenerAccess: Boolean = false,
    val mediaListenerConnected: Boolean = false,
    val mediaSessionDetected: Boolean = false,
    val mediaAppLabel: String? = null,
    val mediaAppPackage: String? = null,
    val playbackState: ExternalMediaPlaybackState = ExternalMediaPlaybackState.UNKNOWN,
    val internalPlayerActive: Boolean = false
) {
    val processingPathVerified: Boolean = false
    val processingStatus: String = "External DSP adapter is not attached; signal path not verified."
}

internal fun mapExternalPlaybackState(state: Int?): ExternalMediaPlaybackState = when (state) {
    PlaybackState.STATE_PLAYING,
    PlaybackState.STATE_FAST_FORWARDING,
    PlaybackState.STATE_REWINDING -> ExternalMediaPlaybackState.PLAYING
    PlaybackState.STATE_BUFFERING -> ExternalMediaPlaybackState.BUFFERING
    PlaybackState.STATE_CONNECTING -> ExternalMediaPlaybackState.CONNECTING
    PlaybackState.STATE_PAUSED -> ExternalMediaPlaybackState.PAUSED
    PlaybackState.STATE_STOPPED,
    PlaybackState.STATE_NONE -> ExternalMediaPlaybackState.STOPPED
    PlaybackState.STATE_ERROR -> ExternalMediaPlaybackState.ERROR
    else -> ExternalMediaPlaybackState.UNKNOWN
}

/**
 * Android returns active media controllers in priority order. Prefer the first
 * playing/buffering/connecting source, then retain the first paused/known session.
 */
internal fun selectPrimaryExternalMediaSession(
    sessions: List<ExternalMediaSessionSnapshot>
): ExternalMediaSessionSnapshot? = sessions.firstOrNull { it.isActive } ?: sessions.firstOrNull()

object ExternalAudioStatusHub {
    @Volatile
    var current: ExternalAudioStatusSnapshot = ExternalAudioStatusSnapshot()
        private set

    private val listeners = CopyOnWriteArraySet<(ExternalAudioStatusSnapshot) -> Unit>()

    fun observe(listener: (ExternalAudioStatusSnapshot) -> Unit): AutoCloseable {
        listeners.add(listener)
        listener(current)
        return AutoCloseable { listeners.remove(listener) }
    }

    fun setServiceState(running: Boolean, bypassed: Boolean) {
        publish(current.copy(serviceRunning = running, bypassed = if (running) bypassed else false))
    }

    fun setMediaListenerState(accessGranted: Boolean, connected: Boolean) {
        val safeConnected = accessGranted && connected
        publish(
            current.copy(
                notificationListenerAccess = accessGranted,
                mediaListenerConnected = safeConnected,
                mediaSessionDetected = if (safeConnected) current.mediaSessionDetected else false,
                mediaAppLabel = if (safeConnected) current.mediaAppLabel else null,
                mediaAppPackage = if (safeConnected) current.mediaAppPackage else null,
                playbackState = if (safeConnected) current.playbackState else ExternalMediaPlaybackState.UNKNOWN,
                internalPlayerActive = if (safeConnected) current.internalPlayerActive else false
            )
        )
    }

    fun setMediaSessions(sessions: List<ExternalMediaSessionSnapshot>, ownPackageName: String) {
        val externalSessions = sessions.filterNot { it.packageName == ownPackageName }
        val primary = selectPrimaryExternalMediaSession(externalSessions)
        publish(
            current.copy(
                mediaSessionDetected = primary != null,
                mediaAppLabel = primary?.appLabel,
                mediaAppPackage = primary?.packageName,
                playbackState = primary?.playbackState ?: ExternalMediaPlaybackState.UNKNOWN,
                internalPlayerActive = sessions.any {
                    it.packageName == ownPackageName && it.isActive
                }
            )
        )
    }

    private fun publish(next: ExternalAudioStatusSnapshot) {
        current = next
        listeners.forEach { listener ->
            runCatching { listener(next) }
        }
    }
}
