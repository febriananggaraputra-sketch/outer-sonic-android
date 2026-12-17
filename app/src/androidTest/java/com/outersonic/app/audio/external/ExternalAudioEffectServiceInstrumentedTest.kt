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
    fun notificationShowsOnlyActiveOrBypassedWithBypassResumeAndTurnOffActions() {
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

            // Even when an external media session exists, the shade notification
            // must not expose the application name or any track/source metadata.
            ExternalAudioStatusHub.setMediaListenerState(accessGranted = true, connected = true)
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
            ExternalAudioEffectService.start(context)

            assertTrue(
                "Foreground service should report running",
                awaitCondition(5_000) { ExternalAudioStatusHub.current.serviceRunning }
            )
            assertTrue(
                "Foreground notification should be visible",
                awaitCondition(5_000) { currentNotification(manager) != null }
            )

            val active = currentNotification(manager)!!
            assertEquals("Aktif", notificationText(active))
            assertFalse(notificationText(active).contains("Spotify", ignoreCase = true))
            assertEquals(2, active.actions.size)
            assertEquals("Bypass", active.actions[0].title.toString())
            assertEquals("Turn Off", active.actions[1].title.toString())

            active.actions[0].actionIntent.send()
            assertTrue(
                "Bypass should change the notification state",
                awaitCondition(5_000) {
                    currentNotification(manager)?.let {
                        notificationText(it) == "Bypassed" &&
                            it.actions.firstOrNull()?.title?.toString() == "Resume"
                    } == true
                }
            )
            assertTrue(ExternalAudioStatusHub.current.bypassed)

            currentNotification(manager)!!.actions[0].actionIntent.send()
            assertTrue(
                "Resume should restore Aktif and the Bypass action",
                awaitCondition(5_000) {
                    currentNotification(manager)?.let {
                        notificationText(it) == "Aktif" &&
                            it.actions.firstOrNull()?.title?.toString() == "Bypass"
                    } == true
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

    private fun notificationText(notification: Notification): String =
        notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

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
