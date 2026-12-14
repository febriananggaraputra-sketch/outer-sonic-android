package com.outersonic.app.audio.external

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.audio.external.debug.AudioEffectForwardingTestSenderService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Exercises the public OPEN/CLOSE event contract through an exported dynamic receiver.
 *
 * A private isolatedProcess service sends app-private synthetic events so the broadcaster has
 * a real, distinct isolated UID. The test records the OS-provided sender identity with and
 * without the API 34 identity-sharing opt-in. It deliberately does not send Android's protected
 * OPEN/CLOSE system actions: an unprivileged app must not impersonate system_server. No installed
 * or system package is modified and no AudioEffect is created or attached.
 *
 * This is a transport/identity test only. It does not prove that Spotify, YouTube, or another
 * real media player sends these events or that an external audio signal is processed.
 */
@RunWith(AndroidJUnit4::class)
class AudioEffectDirectDynamicReceiverInstrumentedTest {

    @Test
    fun exportedReceiverObservesOpenCloseAndSenderIdentityOptIn() {
        val receiverContext = InstrumentationRegistry.getInstrumentation().targetContext
        val sessionId = (SystemClock.elapsedRealtime() % Int.MAX_VALUE)
            .toInt()
            .coerceAtLeast(1)
        val observedEvents = Collections.synchronizedList(mutableListOf<ObservedEvent>())
        val receivedEvents = CountDownLatch(2)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val senderPackage: String?
                val senderUid: Int
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    senderPackage = sentFromPackage
                    senderUid = sentFromUid
                } else {
                    senderPackage = null
                    senderUid = Process.INVALID_UID
                }

                observedEvents += ObservedEvent(
                    action = intent.action,
                    sourcePackageExtra = intent.getStringExtra(EXTRA_PACKAGE_NAME),
                    sessionId = if (intent.hasExtra(EXTRA_AUDIO_SESSION)) {
                        intent.getIntExtra(EXTRA_AUDIO_SESSION, Int.MIN_VALUE)
                    } else {
                        null
                    },
                    senderPackage = senderPackage,
                    senderUid = senderUid
                )
                receivedEvents.countDown()
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_OPEN)
            addAction(ACTION_CLOSE)
        }
        val mainHandler = Handler(Looper.getMainLooper())
        val senderService = ComponentName(
            receiverContext,
            AudioEffectForwardingTestSenderService::class.java
        )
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
        var receiverRegistered = false
        var senderBound = false

        try {
            registerExportedReceiver(
                context = receiverContext,
                receiver = receiver,
                filter = filter,
                handler = mainHandler
            )
            receiverRegistered = true

            senderBound = receiverContext.bindService(
                Intent().setComponent(senderService),
                connection,
                Context.BIND_AUTO_CREATE
            )
            assertTrue("Could not bind the private isolated-UID sender", senderBound)
            assertTrue(
                "Timed out binding the isolated-UID sender",
                senderConnected.await(SERVICE_BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            )
            val isolatedSender = requireNotNull(senderReference.get())

            val openAcknowledgement = sendSessionEvent(
                sender = isolatedSender,
                action = ACTION_OPEN,
                sessionId = sessionId,
                targetPackage = receiverContext.packageName,
                shareIdentity = false
            )
            assertTrue("OPEN sender service must run with an isolated UID", openAcknowledgement.isolated)
            assertTrue(Process.isIsolatedUid(openAcknowledgement.uid))
            assertFalse(
                "The isolated sender must differ from the app's ordinary UID",
                openAcknowledgement.uid == Process.myUid()
            )
            assertEquals("OPEN broadcast send failed", null, openAcknowledgement.sendError)

            val identityOptInSupported =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            val closeAcknowledgement = sendSessionEvent(
                sender = isolatedSender,
                action = ACTION_CLOSE,
                sessionId = sessionId,
                targetPackage = receiverContext.packageName,
                shareIdentity = identityOptInSupported
            )
            assertTrue("CLOSE sender service must run with an isolated UID", closeAcknowledgement.isolated)
            assertEquals(openAcknowledgement.uid, closeAcknowledgement.uid)
            assertEquals("CLOSE broadcast send failed", null, closeAcknowledgement.sendError)
            assertEquals(identityOptInSupported, closeAcknowledgement.identityShared)

            assertTrue(
                "The exported dynamic receiver did not observe both synthetic session events",
                receivedEvents.await(EVENT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            )

            val snapshot = synchronized(observedEvents) { observedEvents.toList() }
            assertEquals("Expected exactly one OPEN and one CLOSE", 2, snapshot.size)
            val openEvent = snapshot.single { it.action == ACTION_OPEN }
            val closeEvent = snapshot.single { it.action == ACTION_CLOSE }

            listOf(openEvent, closeEvent).forEach { event ->
                assertEquals(receiverContext.packageName, event.sourcePackageExtra)
                assertEquals(sessionId, event.sessionId)
            }

            if (identityOptInSupported) {
                assertEquals(
                    "A sender that did not opt in must not expose its identity",
                    Process.INVALID_UID,
                    openEvent.senderUid
                )
                assertEquals(null, openEvent.senderPackage)
                assertEquals(
                    "Opted-in OS sender UID must match the isolated service UID",
                    closeAcknowledgement.uid,
                    closeEvent.senderUid
                )
                assertTrue(
                    "Opted-in sender identity must retain the isolated UID",
                    Process.isIsolatedUid(closeEvent.senderUid)
                )
                // UID is authoritative for this isolated process check; package attribution can
                // vary by platform build, so keep the package name as diagnostic metadata only.
            }

            Log.i(
                TAG,
                "direct_dynamic_session_events_observed=true " +
                    "isolatedSenderUid=" + closeAcknowledgement.uid +
                    " isolatedSender=true " +
                    "openOsSenderPackage=" + (openEvent.senderPackage ?: "unavailable") +
                    " openOsSenderUid=" + openEvent.senderUid +
                    " closeOsSenderPackage=" + (closeEvent.senderPackage ?: "unavailable") +
                    " closeOsSenderUid=" + closeEvent.senderUid +
                    " closeIdentityExplicitlyShared=" + identityOptInSupported
            )
        } finally {
            if (senderBound) {
                receiverContext.unbindService(connection)
            }
            if (receiverRegistered) {
                receiverContext.unregisterReceiver(receiver)
            }
        }
    }

    private fun sendSessionEvent(
        sender: Messenger,
        action: String,
        sessionId: Int,
        targetPackage: String,
        shareIdentity: Boolean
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
                            identityShared = message.data.getBoolean(
                                AudioEffectForwardingTestSenderService.KEY_SENDER_IDENTITY_SHARED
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
                    putString(AudioEffectForwardingTestSenderService.KEY_ACTION, action)
                    putInt(AudioEffectForwardingTestSenderService.KEY_SESSION_ID, sessionId)
                    putString(
                        AudioEffectForwardingTestSenderService.KEY_TARGET_PACKAGE,
                        targetPackage
                    )
                    putBoolean(
                        AudioEffectForwardingTestSenderService.KEY_SHARE_SENDER_IDENTITY,
                        shareIdentity
                    )
                }
            )
            replyTo = replyMessenger
        }
        sender.send(request)
        assertTrue(
            "Isolated sender did not acknowledge the " + action + " attempt",
            latch.await(SERVICE_ACK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        )
        return requireNotNull(acknowledgement.get())
    }

    /**
     * Uses an explicitly exported dynamic receiver on API 33+. The legacy overload is retained
     * only for supported API 26–32 devices where the flags overload does not exist.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerExportedReceiver(
        context: Context,
        receiver: BroadcastReceiver,
        filter: IntentFilter,
        handler: Handler
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(
                receiver,
                filter,
                null,
                handler,
                Context.RECEIVER_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter, null, handler)
        }
    }

    private data class ObservedEvent(
        val action: String?,
        val sourcePackageExtra: String?,
        val sessionId: Int?,
        val senderPackage: String?,
        val senderUid: Int
    )

    private data class SenderAcknowledgement(
        val uid: Int,
        val isolated: Boolean,
        val identityShared: Boolean,
        val sendError: String?
    )

    private companion object {
        const val TAG = "OSFX-DynamicSessionTest"
        // These are app-private test actions, not Android's protected audio-effect session actions.
        const val ACTION_OPEN = "com.outersonic.app.debug.action.TEST_AUDIO_EFFECT_OPEN"
        const val ACTION_CLOSE = "com.outersonic.app.debug.action.TEST_AUDIO_EFFECT_CLOSE"
        const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
        const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
        const val EVENT_TIMEOUT_MS = 5_000L
        const val SERVICE_BIND_TIMEOUT_MS = 10_000L
        const val SERVICE_ACK_TIMEOUT_MS = 5_000L
    }
}
