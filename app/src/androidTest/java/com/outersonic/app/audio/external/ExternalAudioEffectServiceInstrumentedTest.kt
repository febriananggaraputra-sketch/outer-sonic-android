package com.outersonic.app.audio.external

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioEffectServiceInstrumentedTest {
    @Test
    fun notificationActionsBypassResumeAndStopTheForegroundService() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val scenario = ActivityScenario.launch(MainActivity::class.java)

        try {
            if (Build.VERSION.SDK_INT >= 33) {
                instrumentation.uiAutomation.grantRuntimePermission(
                    context.packageName,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            }

            val manager = context.getSystemService(NotificationManager::class.java)
            assertNotNull(manager)
            ExternalAudioStatusHub.setMediaListenerState(accessGranted = false, connected = false)
            ExternalAudioStatusHub.setMediaSessions(emptyList(), context.packageName)
            ExternalAudioEffectService.start(context)

            assertTrue(
                "Foreground service should report running",
                awaitCondition(5_000) { ExternalAudioStatusHub.current.serviceRunning }
            )
            assertTrue(
                "Foreground notification should be visible",
                awaitCondition(5_000) { currentNotification(manager) != null }
            )

            assertTrue(
                "Notification should explain that Notification Access is required",
                awaitCondition(5_000) {
                    currentNotification(manager)?.extras
                        ?.getCharSequence(Notification.EXTRA_TEXT)
                        ?.contains("enable Notification Access") == true
                }
            )

            ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = false)
            assertTrue(
                "Notification should distinguish an enabled permission from a disconnected listener",
                awaitCondition(5_000) {
                    currentNotification(manager)?.extras
                        ?.getCharSequence(Notification.EXTRA_TEXT)
                        ?.contains("media listener is not connected") == true
                }
            )

            ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
            ExternalAudioStatusHub.setMediaSessions(emptyList(), context.packageName)
            assertTrue(
                "Notification should distinguish a connected listener with no active media session",
                awaitCondition(5_000) {
                    currentNotification(manager)?.extras
                        ?.getCharSequence(Notification.EXTRA_TEXT)
                        ?.contains("No active media session detected") == true
                }
            )

            ExternalAudioStatusHub.setMediaSessions(
                listOf(
                    ExternalMediaSessionSnapshot(
                        packageName = "com.spotify.music",
                        appLabel = "Spotify",
                        playbackState = ExternalMediaPlaybackState.PLAYING
                    )
                ),
                context.packageName
            )
            assertTrue(
                "Notification should refresh when the active media source changes",
                awaitCondition(5_000) {
                    currentNotification(manager)?.extras
                        ?.getCharSequence(Notification.EXTRA_TEXT)
                        ?.contains("Spotify · Playing") == true
                }
            )

            val started = currentNotification(manager)!!
            assertEquals(2, started.actions.size)
            assertEquals("Bypass", started.actions[0].title.toString())
            assertEquals("Turn Off", started.actions[1].title.toString())
            assertTrue(
                "External audio must remain unverified in this service-only slice",
                started.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
                    .contains("not verified", ignoreCase = true)
            )

            started.actions[0].actionIntent.send()
            assertTrue(
                "Bypass should update the foreground notification",
                awaitCondition(5_000) {
                    currentNotification(manager)?.actions?.firstOrNull()?.title?.toString() == "Resume"
                }
            )
            assertTrue(ExternalAudioStatusHub.current.bypassed)

            currentNotification(manager)!!.actions[0].actionIntent.send()
            assertTrue(
                "Resume should restore the Bypass action",
                awaitCondition(5_000) {
                    currentNotification(manager)?.actions?.firstOrNull()?.title?.toString() == "Bypass"
                }
            )
            assertFalse(ExternalAudioStatusHub.current.bypassed)

            currentNotification(manager)!!.actions[1].actionIntent.send()
            assertTrue(
                "Turn Off should remove the foreground notification",
                awaitCondition(5_000) { currentNotification(manager) == null }
            )
            assertFalse(ExternalAudioStatusHub.current.serviceRunning)
            assertNull(currentNotification(manager))
        } finally {
            runCatching {
                ExternalAudioEffectService.sendAction(
                    context,
                    ExternalAudioEffectService.ACTION_STOP
                )
            }
            ExternalAudioStatusHub.setMediaListenerState(
                accessGranted = false,
                connected = false
            )
            ExternalAudioStatusHub.setServiceState(running = false, bypassed = false)
            scenario.close()
        }
    }

    private fun currentNotification(manager: NotificationManager?): Notification? {
        return manager?.activeNotifications
            ?.firstOrNull { it.id == ExternalAudioEffectService.NOTIFICATION_ID }
            ?.notification
    }

    private fun awaitCondition(timeoutMillis: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return true
            SystemClock.sleep(50)
        }
        return condition()
    }
}
