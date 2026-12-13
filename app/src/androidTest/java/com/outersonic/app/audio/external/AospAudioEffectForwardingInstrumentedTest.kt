package com.outersonic.app.audio.external

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.os.IBinder
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.audio.external.debug.AudioEffectControlSessionProbeReceiver
import com.outersonic.app.audio.external.debug.AudioEffectForwardingTestSenderService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Emulator-only verification of the AOSP AudioService -> MusicFxHelper forwarding path.
 *
 * A private isolated-UID service emits synthetic OPEN/CLOSE announcements. MusicFX's control-panel
 * receiver is disabled only for the test window so the system helper can select the debug probe.
 * Component state is restored in finally. No AudioEffect is created or attached, no audible audio
 * is processed, and no real third-party player is represented by this synthetic event.
 */
@RunWith(AndroidJUnit4::class)
class AospAudioEffectForwardingInstrumentedTest {

    @Test
    fun systemForwarderCanReachProbeWhileDirectIsolatedSenderIsDenied() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packageManager = context.packageManager
        // The CI emulator uses the primary system user.
        val userId = 0
        val probeComponent = ComponentName(
            context,
            AudioEffectControlSessionProbeReceiver::class.java
        )
        val senderServiceComponent = ComponentName(
            context,
            AudioEffectForwardingTestSenderService::class.java
        )
        val musicFxComponent = ComponentName(
            MUSIC_FX_PACKAGE,
            MUSIC_FX_RECEIVER_CLASS
        )
        val originalProbeState = packageManager.getComponentEnabledSetting(probeComponent)
        val originalMusicFxState = packageManager.getComponentEnabledSetting(musicFxComponent)
        val sessionId = (SystemClock.elapsedRealtime() % Int.MAX_VALUE)
            .toInt()
            .coerceAtLeast(1)

        val senderConnected = CountDownLatch(1)
        val senderReference = AtomicReference<Messenger?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                senderReference.set(Messenger(service))
                senderConnected.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                senderReference.set(null)
            }
        }
        var senderBound = false
        var openMayHaveBeenForwarded = false
        var failure: Throwable? = null
        var isolatedSenderUid = -1

        try {
            assertEquals(
                "The debug probe must begin in its manifest-disabled state",
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                originalProbeState
            )
            assertFalse(
                queryReceivers(packageManager, ACTION_OPEN)
                    .any { it.isProbe(context.packageName) }
            )

            val initialCandidates = queryReceivers(packageManager, ACTION_OPEN)
            assertTrue(
                "Expected the AOSP MusicFX control-panel receiver on this CI image",
                initialCandidates.any {
                    it.activityInfo.packageName == MUSIC_FX_PACKAGE &&
                        it.activityInfo.name == MUSIC_FX_RECEIVER_CLASS
                }
            )

            @Suppress("DEPRECATION")
            val permissionInfo = packageManager.getPermissionInfo(RECEIVER_PERMISSION, 0)
            assertEquals(0x12, permissionInfo.protectionLevel)
            assertEquals(
                PackageManager.PERMISSION_DENIED,
                context.checkSelfPermission(RECEIVER_PERMISSION)
            )

            val bindIntent = Intent().setComponent(senderServiceComponent)
            senderBound = context.bindService(
                bindIntent,
                connection,
                Context.BIND_AUTO_CREATE
            )
            assertTrue("Could not bind the private isolated-UID sender", senderBound)
            assertTrue(
                "Timed out binding the isolated-UID sender",
                senderConnected.await(SERVICE_BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            )
            val isolatedSender = requireNotNull(senderReference.get())

            packageManager.setComponentEnabledSetting(
                probeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            val disableOutput = setComponentState(
                musicFxComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                userId
            )
            Log.i(TAG, "disable_musicfx_component_output=${disableOutput.trim()}")
            assertTrue(
                "PackageManager shell did not confirm disabling MusicFX receiver: $disableOutput",
                disableOutput.contains("new state: disabled", ignoreCase = true)
            )
            val candidatesAfterDisable = queryReceivers(packageManager, ACTION_OPEN)
            assertFalse(
                "MusicFX receiver is still discoverable after the disable command: $candidatesAfterDisable",
                candidatesAfterDisable.any {
                    it.activityInfo.packageName == MUSIC_FX_PACKAGE &&
                        it.activityInfo.name == MUSIC_FX_RECEIVER_CLASS
                }
            )

            val candidatesWithProbe = queryReceivers(packageManager, ACTION_OPEN)
            candidatesWithProbe.forEachIndexed { index, resolveInfo ->
                Log.i(
                    TAG,
                    "isolated_candidate_order=$index " +
                        "receiver=${resolveInfo.activityInfo.packageName}/${resolveInfo.activityInfo.name}"
                )
            }
            assertTrue(
                "The Outer Sonic probe must be the first app-visible candidate after disabling MusicFX",
                candidatesWithProbe.firstOrNull()?.isProbe(context.packageName) == true
            )

            // First send a package-targeted broadcast from the isolated UID. It must be denied.
            executeShell("logcat -c")
            val directAck = sendFromIsolatedSender(
                sender = isolatedSender,
                action = ACTION_OPEN,
                sessionId = sessionId,
                targetPackage = context.packageName
            )
            isolatedSenderUid = directAck.uid
            assertTrue("Sender service must really run with an isolated UID", directAck.isolated)
            assertTrue(Process.isIsolatedUid(directAck.uid))
            assertFalse("Isolated sender must differ from the app's ordinary UID", directAck.uid == Process.myUid())
            val directLogs = executeShell("logcat -d -s $PROBE_LOG_TAG:I")
            assertFalse(
                "The isolated sender must not reach the protected receiver directly",
                directLogs.contains("sessionId=$sessionId")
            )

            // Now send the same event without a package target. AudioService receives it and
            // MusicFxHelper should forward it to the first selected receiver from system_server.
            executeShell("logcat -c")
            openMayHaveBeenForwarded = true
            val openAck = sendFromIsolatedSender(
                sender = isolatedSender,
                action = ACTION_OPEN,
                sessionId = sessionId,
                targetPackage = null
            )
            assertEquals(isolatedSenderUid, openAck.uid)
            assertTrue(openAck.isolated)
            val openEvent = awaitProbeEvent(ACTION_OPEN, sessionId)
            assertTrue(openEvent.contains("sourcePackageExtra=${context.packageName}"))
            assertFalse(
                "The forwarded event must not report the original isolated sender UID",
                openEvent.contains("osSenderUid=$isolatedSenderUid")
            )
            Log.i(TAG, "system_forwarded_open_observed=$openEvent")

            val closeAck = sendFromIsolatedSender(
                sender = isolatedSender,
                action = ACTION_CLOSE,
                sessionId = sessionId,
                targetPackage = null
            )
            assertEquals(isolatedSenderUid, closeAck.uid)
            assertTrue(closeAck.isolated)
            val closeEvent = awaitProbeEvent(ACTION_CLOSE, sessionId)
            assertTrue(closeEvent.contains("sourcePackageExtra=${context.packageName}"))
            assertFalse(closeEvent.contains("osSenderUid=$isolatedSenderUid"))
            Log.i(TAG, "system_forwarded_close_observed=$closeEvent")
            openMayHaveBeenForwarded = false
        } catch (throwable: Throwable) {
            failure = throwable
            throw throwable
        } finally {
            val cleanupErrors = mutableListOf<String>()
            val sender = senderReference.get()

            if (openMayHaveBeenForwarded && sender != null) {
                runCatching {
                    sendFromIsolatedSender(
                        sender = sender,
                        action = ACTION_CLOSE,
                        sessionId = sessionId,
                        targetPackage = null
                    )
                }.onFailure {
                    cleanupErrors += "best-effort CLOSE failed: ${it.message}"
                }
            }

            runCatching {
                val restoreOutput = setComponentState(musicFxComponent, originalMusicFxState, userId)
                Log.i(TAG, "restore_musicfx_component_output=${restoreOutput.trim()}")
                val expectedState = when (originalMusicFxState) {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> "new state: default"
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> "new state: enabled"
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> "new state: disabled"
                    else -> error("Unexpected original MusicFX component state: $originalMusicFxState")
                }
                assertTrue(
                    "MusicFX restore command did not confirm '$expectedState': $restoreOutput",
                    restoreOutput.contains(expectedState, ignoreCase = true)
                )
                if (originalMusicFxState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
                    originalMusicFxState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                ) {
                    val restoredCandidates = queryReceivers(packageManager, ACTION_OPEN)
                    assertTrue(
                        "MusicFX receiver was not discoverable after restoring its original state",
                        restoredCandidates.any {
                            it.activityInfo.packageName == MUSIC_FX_PACKAGE &&
                                it.activityInfo.name == MUSIC_FX_RECEIVER_CLASS
                        }
                    )
                }
            }.onFailure {
                cleanupErrors += "MusicFX component restore failed: ${it.message}"
            }

            runCatching {
                packageManager.setComponentEnabledSetting(
                    probeComponent,
                    originalProbeState,
                    PackageManager.DONT_KILL_APP
                )
                assertEquals(
                    originalProbeState,
                    packageManager.getComponentEnabledSetting(probeComponent)
                )
            }.onFailure {
                cleanupErrors += "Outer Sonic probe restore failed: ${it.message}"
            }

            if (senderBound) {
                runCatching { context.unbindService(connection) }.onFailure {
                    cleanupErrors += "Isolated sender unbind failed: ${it.message}"
                }
            }

            if (cleanupErrors.isNotEmpty()) {
                val cleanupFailure = AssertionError(
                    "Test cleanup did not restore all component states: ${cleanupErrors.joinToString()}"
                )
                if (failure != null) {
                    failure.addSuppressed(cleanupFailure)
                } else {
                    throw cleanupFailure
                }
            }
        }
    }

    private fun sendFromIsolatedSender(
        sender: Messenger,
        action: String,
        sessionId: Int,
        targetPackage: String?
    ): SenderAcknowledgement {
        val latch = CountDownLatch(1)
        val acknowledgement = AtomicReference<SenderAcknowledgement?>()
        val replyMessenger = Messenger(
            Handler(Looper.getMainLooper()) { message ->
                if (message.what == AudioEffectForwardingTestSenderService.MSG_SESSION_EVENT_SENT &&
                    message.arg1 == sessionId
                ) {
                    acknowledgement.set(
                        SenderAcknowledgement(
                            uid = message.arg2,
                            isolated = message.data.getBoolean(
                                AudioEffectForwardingTestSenderService.KEY_SENDER_ISOLATED
                            )
                        )
                    )
                    latch.countDown()
                    true
                } else {
                    false
                }
            }
        )

        val request = Message.obtain(
            null,
            AudioEffectForwardingTestSenderService.MSG_SEND_SESSION_EVENT
        ).apply {
            setData(
                Bundle().apply {
                    putString(AudioEffectForwardingTestSenderService.KEY_ACTION, action)
                    putInt(AudioEffectForwardingTestSenderService.KEY_SESSION_ID, sessionId)
                    putString(AudioEffectForwardingTestSenderService.KEY_TARGET_PACKAGE, targetPackage)
                }
            )
            replyTo = replyMessenger
        }
        sender.send(request)
        assertTrue(
            "Isolated sender did not acknowledge $action",
            latch.await(SERVICE_ACK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        )
        return requireNotNull(acknowledgement.get())
    }

    private fun awaitProbeEvent(action: String, sessionId: Int): String {
        val deadline = SystemClock.elapsedRealtime() + EVENT_TIMEOUT_MS
        var lastLog = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            lastLog = executeShell("logcat -d -s $PROBE_LOG_TAG:I")
            val eventLine = lastLog.lineSequence().firstOrNull {
                it.contains("event_observed=true") &&
                    it.contains("action=$action") &&
                    it.contains("sessionId=$sessionId")
            }
            if (eventLine != null) return eventLine
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
        throw AssertionError(
            "Timed out waiting for forwarded $action session $sessionId. Probe logcat: $lastLog"
        )
    }

    private fun executeShellCommandWithStderr(command: String): String {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return "stdout=${executeShell(command)}; stderr=<unavailable before API 34>"
        }

        val descriptors = uiAutomation.executeShellCommandRwe(command)
        val stdoutDescriptor = descriptors[0]
        val stdinDescriptor = descriptors[1]
        val stderrDescriptor = descriptors[2]

        // No command input is required. Close stdin so the process sees EOF.
        ParcelFileDescriptor.AutoCloseOutputStream(stdinDescriptor).close()
        val stdout = ParcelFileDescriptor.AutoCloseInputStream(stdoutDescriptor)
            .bufferedReader()
            .use { it.readText() }
        val stderr = ParcelFileDescriptor.AutoCloseInputStream(stderrDescriptor)
            .bufferedReader()
            .use { it.readText() }
        return "stdout=$stdout; stderr=$stderr"
    }

    private fun executeShell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor)
            .bufferedReader()
            .use { it.readText() }
    }

    private fun setComponentState(
        component: ComponentName,
        state: Int,
        userId: Int
    ): String {
        val command = when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> "default-state"
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> "enable"
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> "disable"
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ->
                error("DISABLED_USER is an application state; use DISABLED for a component")
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED ->
                error("DISABLED_UNTIL_USED is an application state; unsupported for a component")
            else -> error("Unsupported component enabled state: $state")
        }
        return executeShellCommandWithStderr(
            "cmd package $command --user $userId ${component.flattenToString()}"
        )
    }

    @Suppress("DEPRECATION")
    private fun queryReceivers(
        packageManager: PackageManager,
        action: String
    ): List<ResolveInfo> {
        val intent = Intent(action)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryBroadcastReceivers(
                intent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            packageManager.queryBroadcastReceivers(intent, 0)
        }
    }

    private fun ResolveInfo.isProbe(packageName: String): Boolean =
        activityInfo?.let {
            it.packageName == packageName &&
                it.name == AudioEffectControlSessionProbeReceiver::class.java.name
        } == true

    private data class SenderAcknowledgement(
        val uid: Int,
        val isolated: Boolean
    )

    private companion object {
        const val TAG = "OSFX-AospForwardTest"
        const val PROBE_LOG_TAG = "OSFX-ReceiverProbe"
        const val MUSIC_FX_PACKAGE = "com.android.musicfx"
        const val MUSIC_FX_RECEIVER_CLASS = "com.android.musicfx.ControlPanelReceiver"
        const val RECEIVER_PERMISSION = "android.permission.MODIFY_DEFAULT_AUDIO_EFFECTS"
        const val ACTION_OPEN = "android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION"
        const val ACTION_CLOSE = "android.media.action.CLOSE_AUDIO_EFFECT_CONTROL_SESSION"
        const val EVENT_TIMEOUT_MS = 5_000L
        const val POLL_INTERVAL_MS = 100L
        const val SERVICE_BIND_TIMEOUT_MS = 10_000L
        const val SERVICE_ACK_TIMEOUT_MS = 5_000L
    }
}
