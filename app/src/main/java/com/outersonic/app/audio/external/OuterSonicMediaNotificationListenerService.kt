package com.outersonic.app.audio.external

import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log

/**
 * User-enabled listener used only to identify media-session owner and playback state.
 * Notification payloads, message text, track title and artist are deliberately ignored.
 */
class OuterSonicMediaNotificationListenerService : NotificationListenerService() {
    private data class CallbackRegistration(
        val controller: MediaController,
        val callback: MediaController.Callback
    )

    private val callbacks = mutableMapOf<MediaSession.Token, CallbackRegistration>()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private var sessionManager: MediaSessionManager? = null
    private var activeSessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        unregisterActiveSessionsListener()
        val manager = getSystemService(MediaSessionManager::class.java)
        if (manager == null) {
            sessionManager = null
            ExternalAudioStatusHub.setMediaListenerState(
                accessGranted = ExternalAudioAccess.hasNotificationListenerAccess(this),
                connected = false
            )
            Log.w(TAG, "MediaSessionManager is unavailable on this device.")
            return
        }
        sessionManager = manager
        val component = ComponentName(
            this,
            OuterSonicMediaNotificationListenerService::class.java
        )
        val activeListener = MediaSessionManager.OnActiveSessionsChangedListener {
            refreshActiveSessions()
        }
        activeSessionsListener = activeListener
        try {
            manager.addOnActiveSessionsChangedListener(
                activeListener,
                component,
                mainHandler
            )
        } catch (failure: SecurityException) {
            Log.w(TAG, "Active media-session observation is unavailable.", failure)
            ExternalAudioStatusHub.setMediaListenerState(
                accessGranted = ExternalAudioAccess.hasNotificationListenerAccess(this),
                connected = false
            )
            return
        }
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = true
        )
        refreshActiveSessions()
    }

    override fun onListenerDisconnected() {
        unregisterAllCallbacks()
        unregisterActiveSessionsListener()
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = ExternalAudioAccess.hasNotificationListenerAccess(this),
            connected = false
        )
        sessionManager = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        unregisterAllCallbacks()
        unregisterActiveSessionsListener()
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = ExternalAudioAccess.hasNotificationListenerAccess(this),
            connected = false
        )
        sessionManager = null
        super.onDestroy()
    }

    private fun refreshActiveSessions() {
        val manager = sessionManager ?: run {
            ExternalAudioStatusHub.setMediaListenerState(
                accessGranted = ExternalAudioAccess.hasNotificationListenerAccess(this),
                connected = false
            )
            return
        }
        val controllers = try {
            manager.getActiveSessions(
                ComponentName(this, OuterSonicMediaNotificationListenerService::class.java)
            )
        } catch (failure: SecurityException) {
            Log.w(TAG, "Media-session access was revoked.")
            ExternalAudioStatusHub.setMediaListenerState(
                accessGranted = ExternalAudioAccess.hasNotificationListenerAccess(this),
                connected = false
            )
            return
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Unable to query active media sessions.", failure)
            ExternalAudioStatusHub.setMediaListenerState(
                accessGranted = true,
                connected = false
            )
            return
        }

        val currentTokens = controllers.mapTo(mutableSetOf()) { it.sessionToken }
        callbacks.keys.filter { it !in currentTokens }.forEach { token ->
            callbacks.remove(token)?.let { registration ->
                runCatching {
                    registration.controller.unregisterCallback(registration.callback)
                }
            }
        }

        controllers.forEach { controller ->
            if (callbacks.containsKey(controller.sessionToken)) return@forEach
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) {
                    refreshActiveSessions()
                }

                override fun onSessionDestroyed() {
                    refreshActiveSessions()
                }
            }
            runCatching {
                controller.registerCallback(callback, mainHandler)
                callbacks[controller.sessionToken] = CallbackRegistration(controller, callback)
            }.onFailure {
                Log.w(TAG, "Unable to observe a media controller.", it)
            }
        }

        val snapshots = controllers.map { controller ->
            val packageName = controller.packageName
            val label = runCatching {
                val appInfo = packageManager.getApplicationInfo(packageName, 0)
                packageManager.getApplicationLabel(appInfo).toString()
            }.getOrElse { packageName }
            ExternalMediaSessionSnapshot(
                packageName = packageName,
                appLabel = label.ifBlank { packageName },
                playbackState = mapExternalPlaybackState(controller.playbackState?.state)
            )
        }

        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = true,
            connected = true
        )
        ExternalAudioStatusHub.setMediaSessions(snapshots, packageName)
    }

    private fun unregisterActiveSessionsListener() {
        val listener = activeSessionsListener ?: return
        runCatching {
            sessionManager?.removeOnActiveSessionsChangedListener(listener)
        }
        activeSessionsListener = null
    }

    private fun unregisterAllCallbacks() {
        callbacks.values.forEach { registration ->
            runCatching {
                registration.controller.unregisterCallback(registration.callback)
            }
        }
        callbacks.clear()
    }

    companion object {
        private const val TAG = "OuterSonicMedia"
    }
}
