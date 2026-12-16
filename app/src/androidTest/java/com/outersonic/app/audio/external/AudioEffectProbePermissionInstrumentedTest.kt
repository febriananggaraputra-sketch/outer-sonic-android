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
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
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
 * Verifies the debug probe's receiver-permission boundary without modifying system packages.
 *
 * A private isolated-UID service sends one package-targeted synthetic OPEN broadcast. The test
 * verifies that this unprivileged sender cannot deliver to the protected Outer Sonic probe.
 * It does not exercise AOSP MusicFxHelper forwarding or process any audio.
 */
@RunWith(AndroidJUnit4::class)
class AudioEffectProbePermissionInstrumentedTest {

    @Test
    fun isolatedUidCannotDeliverDirectlyToProtectedProbe() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packageManager = context.packageManager
        val probeComponent = ComponentName(
            context,
            AudioEffectControlSessionProbeReceiver::class.java
        )
        val senderServiceComponent = ComponentName(
            context,
            AudioEffectForwardingTestSenderService::class.java
        )
        val originalProbeState = packageManager.getComponentEnabledSetting(probeComponent)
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
        var failure: Throwable? = null

        try {
            assertEquals(
                "The debug probe must begin in its manifest-disabled state",
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                originalProbeState
            )
            assertFalse(
                "The disabled probe must not appear in the app-visible receiver query",
                queryReceivers(packageManager, ACTION_OPEN)
                    .any { it.isProbe(context.packageName) }
            )

            @Suppress("DEPRECATION")
            val permissionInfo = packageManager.getPermissionInfo(RECEIVER_PERMISSION, 0)
            assertEquals(0x12, permissionInfo.protectionLevel)
            assertEquals(
                PackageManager.PERMISSION_DENIED,
                context.checkSelfPermission(RECEIVER_PERMISSION)
            )

            senderBound = context.bindService(
                Intent().setComponent(senderServiceComponent),
                connection,
                Context.BIND_AUTO_CREATE
            )
            assertTrue("Could not bind the private isolated-UID sender", senderBound)
            assertTrue(
                "Timed out binding the isolated-UID sender",
                senderConnected.await(SERVICE_BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            )
            val isolatedSender = requireNotNull(senderReference.get())

            // Only change the component owned by this app; never modify MusicFX or another package.
            packageManager.setComponentEnabledSetting(
                probeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            assertEquals(
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                packageManager.getComponentEnabledSetting(probeComponent)
            )
            assertTrue(
                "The enabled Outer Sonic probe should appear in the app-visible query",
                queryReceivers(packageManager, ACTION_OPEN)
                    .any { it.isProbe(context.packageName) }
            )

            executeShell("logcat -c")
            val acknowledgement = sendDirectOpen(
                sender = isolatedSender,
                sessionId = sessionId,
                targetPackage = context.packageName
            )
            assertTrue("Sender service must run with an isolated UID", acknowledgement.isolated)
            assertTrue(Process.isIsolatedUid(acknowledgement.uid))
            assertFalse(
                "The isolated sender must differ from the app's ordinary UID",
                acknowledgement.uid == Process.myUid()
            )

            // Allow a wrongly delivered event to reach Logcat before checking the probe.
            SystemClock.sleep(DIRECT_DELIVERY_SETTLE_MS)
            val probeLogs = executeShell("logcat -d -s $PROBE_LOG_TAG:I")
            assertFalse(
                "An unprivileged isolated sender must not reach the protected receiver directly. " +
                    "sendBroadcast SecurityException=${acknowledgement.sendError}; logs=$probeLogs",
                probeLogs.lineSequence().any {
                    it.contains("event_observed=true") &&
                        it.contains("action=$ACTION_OPEN") &&
                        it.contains("sessionId=$sessionId")
                }
            )
            Log.i(
                TAG,
                "direct_isolated_sender_blocked=true sessionId=$sessionId " +
                    "senderUid=${acknowledgement.uid} " +
                    "sendBroadcastSecurityException=${acknowledgement.sendError ?: "none"}"
            )
        } catch (throwable: Throwable) {
            failure = throwable
            throw throwable
        } finally {
            val cleanupErrors = mutableListOf<String>()

            runCatching {
                packageManager.setComponentEnabledSetting(
                    probeComponent,
                    originalProbeState,
                    PackageManager.DONT_KILL_APP
                )
                assertEquals(
                    "Outer Sonic probe enabled state must be restored",
                    originalProbeState,
                    packageManager.getComponentEnabledSetting(probeComponent)
                )
                assertFalse(
                    "The restored manifest-disabled probe must be absent from app-visible queries",
                    queryReceivers(packageManager, ACTION_OPEN)
                        .any { it.isProbe(context.packageName) }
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
                    "Test cleanup failed: ${cleanupErrors.joinToString()}"
                )
                if (failure != null) {
                    failure.addSuppressed(cleanupFailure)
                } else {
                    throw cleanupFailure
                }
            }
        }
    }

    private fun sendDirectOpen(
        sender: Messenger,
        sessionId: Int,
        targetPackage: String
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
                            ),
                            sendError = message.data.getString(
                                AudioEffectForwardingTestSenderService.KEY_SEND_ERROR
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
                    putString(
                        AudioEffectForwardingTestSenderService.KEY_ACTION,
                        ACTION_OPEN
                    )
                    putInt(
                        AudioEffectForwardingTestSenderService.KEY_SESSION_ID,
                        sessionId
                    )
                    putString(
                        AudioEffectForwardingTestSenderService.KEY_TARGET_PACKAGE,
                        targetPackage
                    )
                }
            )
            replyTo = replyMessenger
        }
        sender.send(request)
        assertTrue(
            "Isolated sender did not acknowledge the direct OPEN attempt",
            latch.await(SERVICE_ACK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        )
        return requireNotNull(acknowledgement.get())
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

    private fun executeShell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor)
            .bufferedReader()
            .use { it.readText() }
    }

    private data class SenderAcknowledgement(
        val uid: Int,
        val isolated: Boolean,
        val sendError: String?
    )

    private companion object {
        const val TAG = "OSFX-DirectProbeTest"
        const val PROBE_LOG_TAG = "OSFX-ReceiverProbe"
        const val RECEIVER_PERMISSION = "android.permission.MODIFY_DEFAULT_AUDIO_EFFECTS"
        const val ACTION_OPEN = "android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION"
        const val DIRECT_DELIVERY_SETTLE_MS = 300L
        const val SERVICE_BIND_TIMEOUT_MS = 10_000L
        const val SERVICE_ACK_TIMEOUT_MS = 5_000L
    }
}
