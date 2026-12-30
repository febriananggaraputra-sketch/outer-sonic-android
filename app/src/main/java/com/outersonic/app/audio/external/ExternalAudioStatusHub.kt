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

data class AppAudioSessionEqualizerSnapshot(
    val packageName: String,
    val appLabel: String,
    val audioSessionId: Int,
    val state: LegacyGlobalEqualizerState,
    val presetLabel: String? = null,
    val bandCount: Int = 0,
    val message: String
)

data class ExternalAudioStatusSnapshot(
    val serviceRunning: Boolean = false,
    val bypassed: Boolean = false,
    val notificationListenerAccess: Boolean = false,
    val mediaListenerConnected: Boolean = false,
    val mediaSessionDetected: Boolean = false,
    val externalMediaSessions: List<ExternalMediaSessionSnapshot> = emptyList(),
    val appAudioSessionEqualizers: List<AppAudioSessionEqualizerSnapshot> = emptyList(),
    val mediaAppLabel: String? = null,
    val mediaAppPackage: String? = null,
    val playbackState: ExternalMediaPlaybackState = ExternalMediaPlaybackState.UNKNOWN,
    val internalPlayerActive: Boolean = false,
    val globalOutputEqualizer: LegacyGlobalEqualizerSnapshot = LegacyGlobalEqualizerSnapshot(),
    val sessionEventOrigin: ExternalAudioSessionEventOrigin = ExternalAudioSessionEventOrigin.NONE,
    val sessionEventAction: ExternalAudioSessionEventAction = ExternalAudioSessionEventAction.NONE,
    val senderIdentityStatus: ExternalAudioSenderIdentityStatus =
        ExternalAudioSenderIdentityStatus.NOT_CHECKED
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

/** Keep a user-requested bypass sticky across player audio-session recreation. */
internal fun shouldAutoAttachPlayerSessionEffect(
    globalOutputRequested: Boolean,
    bypassed: Boolean
): Boolean = globalOutputRequested && !bypassed

/**
 * Accept player-provided audio-session broadcasts only for a currently active,
 * externally detected media app. Session 0 is reserved for the global-mix path.
 */
internal fun shouldAttachAppAudioSessionEffect(
    packageName: String?,
    audioSessionId: Int,
    activeMediaSessions: List<ExternalMediaSessionSnapshot>,
    ownPackageName: String
): Boolean {
    val sourcePackage = packageName?.takeIf { it.isNotBlank() } ?: return false
    return sourcePackage != ownPackageName &&
        audioSessionId > 0 &&
        activeMediaSessions.any { it.packageName == sourcePackage && it.isActive }
}

/** Bypass/Resume controls are meaningful only while an owned native EQ controller exists. */
internal fun canToggleGlobalOutputEqualizer(status: ExternalAudioStatusSnapshot): Boolean {
    val globalToggleAvailable = status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
        status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.BYPASSED
    val appSessionToggleAvailable = status.appAudioSessionEqualizers.any {
        it.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            it.state == LegacyGlobalEqualizerState.BYPASSED
    }
    return status.serviceRunning && (globalToggleAvailable || appSessionToggleAvailable)
}

/** Reject stale Bypass commands when no native controller currently owns the EQ. */
internal fun canBypassGlobalOutputEqualizer(
    status: ExternalAudioStatusSnapshot,
    controllerAvailable: Boolean
): Boolean =
    status.serviceRunning &&
        controllerAvailable &&
        (status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            status.appAudioSessionEqualizers.any {
                it.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED
            })

/** A stale Resume command must not silently start a status-only service. */
internal fun shouldResumeGlobalOutputEqualizer(
    status: ExternalAudioStatusSnapshot,
    controllerAvailable: Boolean,
    globalOutputRequested: Boolean
): Boolean =
    status.serviceRunning &&
        (status.bypassed ||
            status.globalOutputEqualizer.state == LegacyGlobalEqualizerState.BYPASSED ||
            status.appAudioSessionEqualizers.any {
                it.state == LegacyGlobalEqualizerState.BYPASSED
            }) &&
        (controllerAvailable || globalOutputRequested)

/**
 * A foreground service or an effect-controller handle is not proof of audible output.
 * A player-session attachment is reported separately from the deprecated session-0 fallback.
 */
internal fun externalAudioServiceStatusLabel(status: ExternalAudioStatusSnapshot): String {
    if (!status.serviceRunning) return "Nonaktif"

    val activeSessionEffect = status.appAudioSessionEqualizers.firstOrNull {
        it.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            it.state == LegacyGlobalEqualizerState.BYPASSED
    }
    if (activeSessionEffect != null) {
        return when (activeSessionEffect.state) {
            LegacyGlobalEqualizerState.BYPASSED ->
                "${activeSessionEffect.appLabel} · session EQ bypassed"
            else ->
                "${activeSessionEffect.appLabel} · session EQ attached · path not measured"
        }
    }

    val failedSessionEffect = status.appAudioSessionEqualizers.firstOrNull()
    val globalState = status.globalOutputEqualizer.state
    if (failedSessionEffect != null && globalState == LegacyGlobalEqualizerState.CONTROL_ACQUIRED) {
        return "${failedSessionEffect.appLabel} session EQ unavailable · global control only"
    }
    if (failedSessionEffect != null && globalState == LegacyGlobalEqualizerState.BYPASSED) {
        return "${failedSessionEffect.appLabel} session EQ unavailable · Bypassed"
    }
    if (failedSessionEffect != null) {
        return "${failedSessionEffect.appLabel} · session EQ unavailable"
    }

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
        publish(
            current.copy(
                serviceRunning = running,
                bypassed = if (running) bypassed else false,
                sessionEventOrigin = if (running) current.sessionEventOrigin else
                    ExternalAudioSessionEventOrigin.NONE,
                sessionEventAction = if (running) current.sessionEventAction else
                    ExternalAudioSessionEventAction.NONE,
                senderIdentityStatus = if (running) current.senderIdentityStatus else
                    ExternalAudioSenderIdentityStatus.NOT_CHECKED
            )
        )
    }

    /** Records an event only after OS sender package/UID validation succeeds. */
    fun setLastAudioEffectSessionEvent(
        origin: ExternalAudioSessionEventOrigin,
        action: ExternalAudioSessionEventAction,
        senderIdentityStatus: ExternalAudioSenderIdentityStatus
    ) {
        publish(
            current.copy(
                sessionEventOrigin = origin,
                sessionEventAction = action,
                senderIdentityStatus = senderIdentityStatus
            )
        )
    }

    fun setGlobalOutputEqualizer(snapshot: LegacyGlobalEqualizerSnapshot) {
        publish(current.copy(globalOutputEqualizer = snapshot))
    }

    fun setAppAudioSessionEqualizers(snapshots: List<AppAudioSessionEqualizerSnapshot>) {
        publish(current.copy(appAudioSessionEqualizers = snapshots.toList()))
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
                internalPlayerActive = if (safeConnected) current.internalPlayerActive else false,
                sessionEventOrigin = if (safeConnected) current.sessionEventOrigin else
                    ExternalAudioSessionEventOrigin.NONE,
                sessionEventAction = if (safeConnected) current.sessionEventAction else
                    ExternalAudioSessionEventAction.NONE,
                senderIdentityStatus = if (safeConnected) current.senderIdentityStatus else
                    ExternalAudioSenderIdentityStatus.NOT_CHECKED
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
