package com.outersonic.app.audio.external

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.outersonic.app.R

/**
 * User-started foreground service for External Audio mode status and shade controls.
 *
 * This first service slice deliberately does not attach an AudioEffect. The notification
 * must therefore report signal-path processing as not verified until a separately tested
 * external DSP adapter is implemented.
 */
class ExternalAudioEffectService : Service() {
    private val preferences by lazy {
        getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    private var statusObservation: AutoCloseable? = null
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        statusObservation = ExternalAudioStatusHub.observe { latest ->
            if (foregroundStarted && latest.serviceRunning) {
                updateNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                preferences.edit().putBoolean(KEY_ENABLED, false).apply()
                ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_BYPASS -> {
                preferences.edit().putBoolean(KEY_BYPASSED, true).apply()
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = true)
            }
            ACTION_RESUME -> {
                preferences.edit().putBoolean(KEY_BYPASSED, false).apply()
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
            }
            ACTION_START -> {
                preferences.edit()
                    .putBoolean(KEY_ENABLED, true)
                    .putBoolean(KEY_BYPASSED, false)
                    .apply()
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = false)
            }
            ACTION_REFRESH, null -> {
                val bypassed = preferences.getBoolean(KEY_BYPASSED, false)
                preferences.edit().putBoolean(KEY_ENABLED, true).apply()
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = bypassed)
            }
            else -> {
                val bypassed = preferences.getBoolean(KEY_BYPASSED, false)
                ExternalAudioStatusHub.setServiceState(running = true, bypassed = bypassed)
            }
        }

        startAsForeground()
        updateNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        foregroundStarted = false
        statusObservation?.close()
        statusObservation = null
        ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
    }

    private fun updateNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val status = ExternalAudioStatusHub.current
        val source = if (status.mediaSessionDetected && status.mediaAppLabel != null) {
            status.mediaAppLabel + " · " + status.playbackState.displayLabel
        } else {
            getString(R.string.external_audio_waiting_for_media)
        }
        val mode = if (status.bypassed) {
            getString(R.string.external_audio_bypassed)
        } else {
            getString(R.string.external_audio_service_enabled)
        }
        val detail = source + " · " + mode + " · " +
            getString(R.string.external_audio_signal_not_verified)

        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            ?.let { launchIntent ->
                PendingIntent.getActivity(
                    this,
                    REQUEST_OPEN_APP,
                    launchIntent,
                    pendingIntentFlags()
                )
            }
        val toggleAction = if (status.bypassed) {
            Notification.Action.Builder(
                android.R.drawable.ic_media_play,
                getString(R.string.external_audio_resume),
                servicePendingIntent(ACTION_RESUME, REQUEST_TOGGLE)
            ).build()
        } else {
            Notification.Action.Builder(
                android.R.drawable.ic_media_pause,
                getString(R.string.external_audio_bypass),
                servicePendingIntent(ACTION_BYPASS, REQUEST_TOGGLE)
            ).build()
        }
        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.external_audio_turn_off),
            servicePendingIntent(ACTION_STOP, REQUEST_STOP)
        ).build()

        return Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_outer_sonic_notification)
            .setContentTitle(getString(R.string.external_audio_notification_title))
            .setContentText(detail)
            .setStyle(Notification.BigTextStyle().bigText(detail))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(contentIntent)
            .setShowWhen(false)
            .setOngoing(true)
            .addAction(toggleAction)
            .addAction(stopAction)
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val command = Intent(this, ExternalAudioEffectService::class.java)
            .setAction(action)
            .setPackage(packageName)
        return PendingIntent.getService(
            this,
            requestCode,
            command,
            pendingIntentFlags()
        )
    }

    private fun pendingIntentFlags(): Int {
        return PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
    }

    companion object {
        const val ACTION_START = "com.outersonic.app.action.EXTERNAL_AUDIO_START"
        const val ACTION_BYPASS = "com.outersonic.app.action.EXTERNAL_AUDIO_BYPASS"
        const val ACTION_RESUME = "com.outersonic.app.action.EXTERNAL_AUDIO_RESUME"
        const val ACTION_STOP = "com.outersonic.app.action.EXTERNAL_AUDIO_STOP"
        const val ACTION_REFRESH = "com.outersonic.app.action.EXTERNAL_AUDIO_REFRESH"

        const val NOTIFICATION_CHANNEL_ID = "outer_sonic_external_audio"
        const val NOTIFICATION_ID = 5301

        private const val PREFERENCES_NAME = "external_audio_service"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_BYPASSED = "bypassed"
        private const val REQUEST_OPEN_APP = 5302
        private const val REQUEST_TOGGLE = 5303
        private const val REQUEST_STOP = 5304

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.external_audio_notification_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.external_audio_notification_channel_description)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
                manager.createNotificationChannel(channel)
            }
        }

        fun start(context: Context) {
            ensureNotificationChannel(context)
            val intent = Intent(context, ExternalAudioEffectService::class.java)
                .setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, ExternalAudioEffectService::class.java)
                .setAction(action)
            context.startService(intent)
        }
    }
}
