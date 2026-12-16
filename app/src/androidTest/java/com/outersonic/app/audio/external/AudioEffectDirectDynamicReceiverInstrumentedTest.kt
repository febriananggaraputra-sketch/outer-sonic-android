package com.outersonic.app.audio.external

import android.annotation.SuppressLint
import android.app.BroadcastOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Verifies Android 14+ broadcast sender-identity sharing behavior using app-private test actions.
 *
 * Both the sender and dynamic receiver run under Outer Sonic's ordinary app UID. The first
 * broadcast uses default options; the second explicitly opts in to identity sharing. This test
 * validates API visibility behavior only. It is not a cross-app integration test and does not
 * send Android's protected audio-effect session actions.
 *
 * Cross-app audio-effect forwarding, Spotify/YouTube integration, and actual audio processing
 * are not tested here. The separate isolated-UID probe test continues to validate the protected
 * receiver permission boundary.
 */
@RunWith(AndroidJUnit4::class)
class AudioEffectDirectDynamicReceiverInstrumentedTest {

    @Test
    fun dynamicReceiverObservesSenderIdentityOnlyAfterExplicitOptIn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sessionId = (SystemClock.elapsedRealtime() % Int.MAX_VALUE)
            .toInt()
            .coerceAtLeast(1)
        val appUid = Process.myUid()
        val observedEvents = Collections.synchronizedList(mutableListOf<ObservedEvent>())
        val receivedEvents = CountDownLatch(2)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiveContext: Context, intent: Intent) {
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
        var registered = false

        try {
            registerPrivateReceiver(
                context = context,
                receiver = receiver,
                filter = filter,
                handler = Handler(Looper.getMainLooper())
            )
            registered = true

            val openIntent = sessionIntent(
                action = ACTION_OPEN,
                senderPackage = context.packageName,
                sessionId = sessionId,
                receiverPackage = context.packageName
            )
            // Default broadcast options do not opt in to exposing sender package/UID.
            context.sendBroadcast(openIntent)

            val closeIntent = sessionIntent(
                action = ACTION_CLOSE,
                senderPackage = context.packageName,
                sessionId = sessionId,
                receiverPackage = context.packageName
            )
            val identityOptInSupported =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            if (identityOptInSupported) {
                val options = BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true)
                    .toBundle()
                context.sendBroadcast(closeIntent, null, options)
            } else {
                context.sendBroadcast(closeIntent)
            }

            assertTrue(
                "The dynamic receiver did not observe both app-private synthetic events",
                receivedEvents.await(EVENT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            )

            val snapshot = synchronized(observedEvents) { observedEvents.toList() }
            assertEquals("Expected exactly one OPEN and one CLOSE event", 2, snapshot.size)
            val openEvent = snapshot.single { it.action == ACTION_OPEN }
            val closeEvent = snapshot.single { it.action == ACTION_CLOSE }

            listOf(openEvent, closeEvent).forEach { event ->
                assertEquals(context.packageName, event.sourcePackageExtra)
                assertEquals(sessionId, event.sessionId)
            }

            if (identityOptInSupported) {
                assertEquals(
                    "Default options must hide the sending UID",
                    Process.INVALID_UID,
                    openEvent.senderUid
                )
                assertNull(
                    "Default options must hide the sending package",
                    openEvent.senderPackage
                )
                assertEquals(
                    "Explicit opt-in must expose the sender UID",
                    appUid,
                    closeEvent.senderUid
                )
                assertEquals(
                    "Explicit opt-in must expose the sender package",
                    context.packageName,
                    closeEvent.senderPackage
                )
            }

            Log.i(
                TAG,
                "broadcast_identity_opt_in_verified=true " +
                    "senderAndReceiverSameAppUid=true appUid=$appUid " +
                    "openOsSenderPackage=${openEvent.senderPackage ?: "unavailable"} " +
                    "openOsSenderUid=${openEvent.senderUid} " +
                    "closeOsSenderPackage=${closeEvent.senderPackage ?: "unavailable"} " +
                    "closeOsSenderUid=${closeEvent.senderUid} " +
                    "identityOptInSupported=$identityOptInSupported"
            )
        } finally {
            if (registered) {
                context.unregisterReceiver(receiver)
            }
        }
    }

    /**
     * The test uses a private receiver because its sender is the same app. This avoids exporting
     * a test-only receiver to unrelated installed applications.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerPrivateReceiver(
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
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter, null, handler)
        }
    }

    private fun sessionIntent(
        action: String,
        senderPackage: String,
        sessionId: Int,
        receiverPackage: String
    ): Intent = Intent(action)
        .setPackage(receiverPackage)
        .putExtra(EXTRA_PACKAGE_NAME, senderPackage)
        .putExtra(EXTRA_AUDIO_SESSION, sessionId)

    private data class ObservedEvent(
        val action: String?,
        val sourcePackageExtra: String?,
        val sessionId: Int?,
        val senderPackage: String?,
        val senderUid: Int
    )

    private companion object {
        const val TAG = "OSFX-DynamicSessionTest"
        // App-private synthetic actions; never send Android's protected system actions.
        const val ACTION_OPEN = "com.outersonic.app.debug.action.TEST_AUDIO_EFFECT_OPEN"
        const val ACTION_CLOSE = "com.outersonic.app.debug.action.TEST_AUDIO_EFFECT_CLOSE"
        const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
        const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
        const val EVENT_TIMEOUT_MS = 5_000L
    }
}
