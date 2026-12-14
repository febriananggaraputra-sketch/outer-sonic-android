package com.outersonic.app.audio.external

import android.app.BroadcastOptions
import android.annotation.SuppressLint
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Exercises the public OPEN/CLOSE event contract through an exported dynamic receiver.
 *
 * The instrumentation package acts as a separate synthetic broadcaster and targets only the
 * Outer Sonic test receiver. One event uses the default identity-sharing behavior; the second
 * explicitly opts in through BroadcastOptions. No installed/system package is modified, no
 * manifest receiver is enabled, and no AudioEffect is created or attached.
 *
 * This is a transport/identity test only. It does not prove that Spotify, YouTube, or another
 * real media player sends these events or that an external audio signal is processed.
 */
@RunWith(AndroidJUnit4::class)
class AudioEffectDirectDynamicReceiverInstrumentedTest {

    @Test
    fun exportedReceiverObservesOpenCloseAndSenderIdentityOptIn() {
        // The effect app and instrumentation APK are distinct packages in the test installation.
        val receiverContext = InstrumentationRegistry.getInstrumentation().targetContext
        val senderContext = InstrumentationRegistry.getInstrumentation().context
        assertFalse(
            "The synthetic broadcaster must be a package separate from the receiver app",
            senderContext.packageName == receiverContext.packageName
        )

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
        var registered = false

        try {
            registerExportedReceiver(
                context = receiverContext,
                receiver = receiver,
                filter = filter,
                handler = mainHandler
            )
            registered = true

            val openIntent = sessionIntent(
                action = ACTION_OPEN,
                senderPackage = senderContext.packageName,
                sessionId = sessionId,
                receiverPackage = receiverContext.packageName
            )
            senderContext.sendBroadcast(openIntent)

            val closeIntent = sessionIntent(
                action = ACTION_CLOSE,
                senderPackage = senderContext.packageName,
                sessionId = sessionId,
                receiverPackage = receiverContext.packageName
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = BroadcastOptions.makeBasic()
                    .setShareIdentityEnabled(true)
                    .toBundle()
                senderContext.sendBroadcast(closeIntent, null, options)
            } else {
                senderContext.sendBroadcast(closeIntent)
            }

            assertTrue(
                "The exported dynamic receiver did not observe both synthetic session events",
                receivedEvents.await(EVENT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            )

            val snapshot = synchronized(observedEvents) { observedEvents.toList() }
            assertEquals("Expected exactly one OPEN and one CLOSE", 2, snapshot.size)
            val openEvent = snapshot.single { it.action == ACTION_OPEN }
            val closeEvent = snapshot.single { it.action == ACTION_CLOSE }

            listOf(openEvent, closeEvent).forEach { event ->
                assertEquals(senderContext.packageName, event.sourcePackageExtra)
                assertEquals(sessionId, event.sessionId)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Explicit sender opt-in should make the OS-provided identity available.
                assertEquals(senderContext.packageName, closeEvent.senderPackage)
                assertTrue(
                    "Opted-in sender identity must include a valid UID",
                    closeEvent.senderUid >= 0
                )
            }

            Log.i(
                TAG,
                "direct_dynamic_session_events_observed=true " +
                    "senderPackageExtra=${senderContext.packageName} " +
                    "openOsSenderPackage=${openEvent.senderPackage ?: "unavailable"} " +
                    "openOsSenderUid=${openEvent.senderUid} " +
                    "closeOsSenderPackage=${closeEvent.senderPackage ?: "unavailable"} " +
                    "closeOsSenderUid=${closeEvent.senderUid} " +
                    "closeIdentityExplicitlyShared=${Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE}"
            )
        } finally {
            if (registered) {
                receiverContext.unregisterReceiver(receiver)
            }
        }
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

    private fun sessionIntent(
        action: String,
        senderPackage: String,
        sessionId: Int,
        receiverPackage: String
    ): Intent = Intent(action)
        // Restrict the synthetic event to Outer Sonic's dynamic test receiver. This avoids
        // invoking MusicFX or other system control panels during instrumentation.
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
        const val ACTION_OPEN = "android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION"
        const val ACTION_CLOSE = "android.media.action.CLOSE_AUDIO_EFFECT_CONTROL_SESSION"
        const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
        const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
        const val EVENT_TIMEOUT_MS = 5_000L
    }
}
