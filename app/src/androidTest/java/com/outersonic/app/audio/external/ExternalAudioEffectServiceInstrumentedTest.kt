package com.outersonic.app.audio.external

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.lifecycle.Lifecycle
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
    fun notificationKeepsStatusOnlySeparateAndOffersBypassOnlyWithGlobalControl() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var activityScenarioClosed = false

        try {
            if (Build.VERSION.SDK_INT >= 33) {
                instrumentation.uiAutomation.grantRuntimePermission(
                    context.packageName,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            }

            val manager = context.getSystemService(NotificationManager::class.java)
            assertNotNull(manager)

            // Media-session presence is not a reason to claim DSP is active.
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

            // The service start path creates the versioned channel. Inspect it only
            // after the service has run, not before its lazy channel-creation point.
            val notificationChannel = manager.getNotificationChannel(
                ExternalAudioEffectService.NOTIFICATION_CHANNEL_ID
            )
            assertNotNull("External Audio channel should exist after service start", notificationChannel)
            assertEquals(
                "External Audio channel must use low, non-intrusive importance",
                NotificationManager.IMPORTANCE_LOW,
                notificationChannel.importance
            )
            assertNull("External Audio channel must be silent", notificationChannel.sound)
            assertFalse("External Audio channel must not vibrate", notificationChannel.shouldVibrate())
            assertFalse("External Audio channel must not use notification lights", notificationChannel.shouldShowLights())

            val statusOnly = currentNotification(manager)!!
            assertTrue(
                "Notification updates must never alert repeatedly",
                statusOnly.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
            )
            assertEquals("Status only · DSP unverified", notificationText(statusOnly))
            assertFalse(notificationText(statusOnly).contains("Spotify", ignoreCase = true))
            assertEquals("A status-only service has no effect Bypass action", 1, statusOnly.actions.size)
            assertEquals("Turn Off", statusOnly.actions[0].title.toString())

            // Move the Activity out of the foreground, then finish it entirely.
            // The user-started foreground service and its stop control must remain
            // available independently of the UI lifecycle. This test covers service
            // liveness only; it does not claim that any third-party audio is processed.
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(
                "External Audio service and notification should remain active when the Activity is backgrounded",
                awaitCondition(5_000) {
                    ExternalAudioStatusHub.current.serviceRunning &&
                        currentNotification(manager) != null
                }
            )
            scenario.close()
            activityScenarioClosed = true
            assertTrue(
                "External Audio service and notification should remain active after the Activity is destroyed",
                awaitCondition(5_000) {
                    ExternalAudioStatusHub.current.serviceRunning &&
                        currentNotification(manager) != null
                }
            )

            // A stale action must be rejected by the service itself, not merely hidden in UI.
            ExternalAudioEffectService.sendAction(context, ExternalAudioEffectService.ACTION_BYPASS)
            ExternalAudioEffectService.sendAction(context, ExternalAudioEffectService.ACTION_RESUME)
            assertTrue(
                "Stale actions must leave a status-only service unchanged",
                awaitCondition(5_000) {
                    val notification = currentNotification(manager)
                    notification?.let {
                        notificationText(it) == "Status only · DSP unverified" &&
                            it.actions.size == 1 &&
                            !ExternalAudioStatusHub.current.bypassed
                    } == true
                }
            )

            // Inject only a controller-state snapshot to test notification gating.
            // This does not instantiate an Android AudioEffect or verify an audio path.
            ExternalAudioStatusHub.setGlobalOutputEqualizer(
                LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                    message = "Test-only state: control acquired; signal path not verified."
                )
            )
            assertTrue(
                "Bypass should appear only after native EQ control is reported",
                awaitCondition(5_000) {
                    currentNotification(manager)?.let {
                        notificationText(it) == "Control only · path unverified" &&
                            it.actions.size == 2 &&
                            it.actions[0].title.toString() == "Bypass"
                    } == true
                }
            )
            val controlledRecord = currentNotificationRecord(manager)!!
            val controlled = controlledRecord.notification
            assertEquals("Turn Off", controlled.actions[1].title.toString())

            // Selecting another preset changes the applied preset label, but not the
            // notification's visible status or actions. The service must not repost it.
            val originalPostTime = controlledRecord.postTime
            SystemClock.sleep(100)
            ExternalAudioStatusHub.setGlobalOutputEqualizer(
                LegacyGlobalEqualizerSnapshot(
                    state = LegacyGlobalEqualizerState.CONTROL_ACQUIRED,
                    presetLabel = "Music Reference",
                    message = "A different preset is selected; the service remains controlled."
                )
            )
            assertTrue(
                "A preset selection with unchanged notification content must not repost the notification",
                awaitCondition(1_000) {
                    currentNotificationRecord(manager)?.postTime == originalPostTime
                }
            )

            controlled.actions[1].actionIntent.send()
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
            ExternalAudioStatusHub.setGlobalOutputEqualizer(LegacyGlobalEqualizerSnapshot())
            if (!activityScenarioClosed) scenario.close()
        }
    }

    private fun notificationText(notification: Notification): String =
        notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

    private fun currentNotificationRecord(manager: NotificationManager?): StatusBarNotification? =
        manager?.activeNotifications
            ?.firstOrNull { it.id == ExternalAudioEffectService.NOTIFICATION_ID }

    private fun currentNotification(manager: NotificationManager?): Notification? =
        currentNotificationRecord(manager)?.notification

    private fun awaitCondition(timeoutMillis: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return true
            SystemClock.sleep(50)
        }
        return condition()
    }
}
