package com.outersonic.app.audio.external

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

object ExternalAudioAccess {
    fun hasNotificationPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun areAppNotificationsEnabled(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            ?.areNotificationsEnabled() == true

    fun areExternalAudioNotificationsEnabled(context: Context): Boolean {
        if (!areAppNotificationsEnabled(context)) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(ExternalAudioEffectService.NOTIFICATION_CHANNEL_ID)
            ?: return false
        return isNotificationChannelEnabled(channel.importance)
    }

    internal fun isNotificationChannelEnabled(importance: Int?): Boolean {
        return importance != null && importance > NotificationManager.IMPORTANCE_NONE
    }

    internal fun shouldShowNotificationSettings(
        serviceRunning: Boolean,
        hasNotificationPermission: Boolean,
        notificationsEnabled: Boolean
    ): Boolean = serviceRunning && (!hasNotificationPermission || !notificationsEnabled)

    fun hasNotificationListenerAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val expected = ComponentName(
            context,
            OuterSonicMediaNotificationListenerService::class.java
        )
        return enabled.split(':').any { flattened ->
            ComponentName.unflattenFromString(flattened) == expected
        }
    }

    fun notificationListenerSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun appNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(
            Settings.EXTRA_APP_PACKAGE,
            context.packageName
        )

    fun externalAudioChannelNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(
                Settings.EXTRA_CHANNEL_ID,
                ExternalAudioEffectService.NOTIFICATION_CHANNEL_ID
            )
}
