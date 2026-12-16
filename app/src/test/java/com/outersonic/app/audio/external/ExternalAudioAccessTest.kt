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
}
