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
    val externalMediaSessions: List<ExternalMediaSessionSnapshot> = emptyList(),
    val mediaAppLabel: String? = null,
    val mediaAppPackage: String? = null,
    val playbackState: ExternalMediaPlaybackState = ExternalMediaPlaybackState.UNKNOWN,
    val internalPlayerActive: Boolean = false,
    val globalOutputEqualizer: LegacyGlobalEqualizerSnapshot = LegacyGlobalEqualizerSnapshot()
) {
    val processingPathVerified: Boolean = false
    val processingStatus: String = "External DSP signal path is not independently verified."
}

internal enum class ExternalMediaDetectionState {
    ACCESS_REQUIRED,
    LISTENER_DISCONNECTED,
    SOURCE_AVAILABLE,
    SOURCE_LABEL_UNAVAILABLE,
    INTERNAL_PLAYER_ONLY,
    NO_ACTIVE_MEDIA_SESSION
}

internal data class ExternalMediaDetectionSummary(
    val state: ExternalMediaDetectionState,
    val appLabel: String? = null,
    val playbackState: ExternalMediaPlaybackState = ExternalMediaPlaybackState.UNKNOWN
)

/** Describes only public media-session metadata, independently from DSP routing. */
internal fun summarizeExternalMediaDetection(
    status: ExternalAudioStatusSnapshot
): ExternalMediaDetectionSummary = when {
    !status.notificationListenerAccess ->
        ExternalMediaDetectionSummary(ExternalMediaDetectionState.ACCESS_REQUIRED)
    !status.mediaListenerConnected ->
        ExternalMediaDetectionSummary(ExternalMediaDetectionState.LISTENER_DISCONNECTED)
    status.mediaSessionDetected && !status.mediaAppLabel.isNullOrBlank() ->
        ExternalMediaDetectionSummary(
            state = ExternalMediaDetectionState.SOURCE_AVAILABLE,
            appLabel = status.mediaAppLabel,
            playbackState = status.playbackState
        )
    status.mediaSessionDetected ->
        ExternalMediaDetectionSummary(ExternalMediaDetectionState.SOURCE_LABEL_UNAVAILABLE)
    status.internalPlayerActive ->
        ExternalMediaDetectionSummary(ExternalMediaDetectionState.INTERNAL_PLAYER_ONLY)
    else ->
        ExternalMediaDetectionSummary(ExternalMediaDetectionState.NO_ACTIVE_MEDIA_SESSION)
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

/** Prefer first active media session, then first known paused session. */
internal fun selectPrimaryExternalMediaSession(
    sessions: List<ExternalMediaSessionSnapshot>
): ExternalMediaSessionSnapshot? = sessions.firstOrNull { it.isActive } ?: sessions.firstOrNull()

/** Bypass/Resume controls are meaningful only while the native global EQ is owned or bypassed. */
internal fun canToggleGlobalOutputEqualizer(status: ExternalAudioStatusSnapshot): Boolean =
    status.serviceRunning && (
        status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.BYPASSED
        )

/** Reject stale Bypass commands when no native controller currently owns the EQ. */
internal fun canBypassGlobalOutputEqualizer(
    status: ExternalAudioStatusSnapshot,
    controllerAvailable: Boolean
): Boolean =
    status.serviceRunning &&
        controllerAvailable &&
        status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED

/**
 * A controller may be recreated only for a previously requested experiment restored in
 * BYPASSED state. A stale Resume command must not silently start a status-only service.
 */
internal fun shouldResumeGlobalOutputEqualizer(
    status: ExternalAudioStatusSnapshot,
    controllerAvailable: Boolean,
    globalOutputRequested: Boolean
): Boolean =
    status.serviceRunning &&
        status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.BYPASSED &&
        (controllerAvailable || globalOutputRequested)

/**
 * A foreground service is not evidence that an effect is attached or processing audio.
 * Keep its label tied to the native controller state and never imply a verified signal path.
 */
internal fun externalAudioServiceStatusLabel(status: ExternalAudioStatusSnapshot): String {
    if (!status.serviceRunning) return "Nonaktif"

    val globalState = status.globalOutputEqualizer.state
    return when {
        status.bypassed && canToggleGlobalOutputEqualizer(status) ->
            "Bypassed · path unverified"
        status.bypassed ->
            "Paused · DSP unverified"
        globalState == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ->
            "Control only · path unverified"
        globalState == LegacyGlobalEqualizerState.CONTROL_LOST ->
            "Control lost · DSP unverified"
        globalState == LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED ->
            "Control unavailable"
        globalState == LegacyGlobalEqualizerState.UNSUPPORTED ->
            "Unsupported · playback unchanged"
        globalState == LegacyGlobalEqualizerState.ERROR ->
            "EQ error · path unverified"
        globalState == LegacyGlobalEqualizerState.BYPASSED ->
            "Bypassed · path unverified"
        globalState == LegacyGlobalEqualizerState.CLOSED ->
            "EQ released · DSP unverified"
        else ->
            "Status only · DSP unverified"
    }
}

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

    fun setGlobalOutputEqualizer(snapshot: LegacyGlobalEqualizerSnapshot) {
        publish(current.copy(globalOutputEqualizer = snapshot))
    }

    fun setMediaListenerState(accessGranted: Boolean, connected: Boolean) {
        val safeConnected = accessGranted && connected
        publish(
            current.copy(
                notificationListenerAccess = accessGranted,
                mediaListenerConnected = safeConnected,
                mediaSessionDetected = if (safeConnected) current.mediaSessionDetected else false,
                externalMediaSessions = if (safeConnected) current.externalMediaSessions else emptyList(),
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
                externalMediaSessions = externalSessions.toList(),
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
        listeners.forEach { listener -> runCatching { listener(next) } }
    }
}
