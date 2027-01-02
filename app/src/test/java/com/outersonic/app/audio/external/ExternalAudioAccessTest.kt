package com.outersonic.app.audio.external

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioAccessTest {
    @Test
    fun missingOrBlockedExternalAudioChannelIsUnavailable() {
        assertFalse(ExternalAudioAccess.isNotificationChannelEnabled(null))
        assertFalse(
            ExternalAudioAccess.isNotificationChannelEnabled(NotificationManager.IMPORTANCE_NONE)
        )
    }

    @Test
    fun enabledExternalAudioChannelIsAvailable() {
        assertTrue(
            ExternalAudioAccess.isNotificationChannelEnabled(NotificationManager.IMPORTANCE_LOW)
        )
        assertTrue(
            ExternalAudioAccess.isNotificationChannelEnabled(NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    @Test
    fun notificationSettingsVisibilityRequiresRunningServiceAndBlockedNotifications() {
        assertTrue(
            ExternalAudioAccess.shouldShowNotificationSettings(
                serviceRunning = true,
                hasNotificationPermission = false,
                notificationsEnabled = true
            )
        )
        assertTrue(
            ExternalAudioAccess.shouldShowNotificationSettings(
                serviceRunning = true,
                hasNotificationPermission = true,
                notificationsEnabled = false
            )
        )
        assertFalse(
            ExternalAudioAccess.shouldShowNotificationSettings(
                serviceRunning = false,
                hasNotificationPermission = false,
                notificationsEnabled = false
            )
        )
        assertFalse(
            ExternalAudioAccess.shouldShowNotificationSettings(
                serviceRunning = true,
                hasNotificationPermission = true,
                notificationsEnabled = true
            )
        )
    }

}
