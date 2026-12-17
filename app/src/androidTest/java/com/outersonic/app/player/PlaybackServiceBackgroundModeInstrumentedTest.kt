package com.outersonic.app.player

import android.Manifest
import android.content.ComponentName
import android.content.pm.ServiceInfo
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackServiceBackgroundModeInstrumentedTest {
    @Suppress("DEPRECATION")
    @Test
    fun internalPlayerServiceDeclaresMediaPlaybackForegroundMode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val serviceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, OuterSonicPlaybackService::class.java),
            PackageManager.GET_META_DATA
        )

        assertTrue(
            "MediaSessionService must be registered as a mediaPlayback foreground service",
            serviceInfo.foregroundServiceType and
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK != 0
        )
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            context.checkSelfPermission(Manifest.permission.FOREGROUND_SERVICE)
        )
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            context.checkSelfPermission(Manifest.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK)
        )
    }
}
