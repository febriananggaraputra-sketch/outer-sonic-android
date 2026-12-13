package com.outersonic.app.audio.external.debug

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Build
import android.os.Process
import android.util.Log

/**
 * Private debug-only broadcast sender running under Android's isolated UID.
 *
 * The instrumentation test uses it to prove that a normal, unprivileged sender cannot directly
 * reach the protected probe, while the AOSP system forwarder can. It does not attach AudioEffects
 * or process playback.
 */
class AudioEffectForwardingTestSenderService : Service() {

    private val messenger = Messenger(
        object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(message: Message) {
                if (message.what != MSG_SEND_SESSION_EVENT) {
                    super.handleMessage(message)
                    return
                }

                val data = message.data
                val action = data.getString(KEY_ACTION) ?: return
                val sessionId = data.getInt(KEY_SESSION_ID)
                val targetPackage = data.getString(KEY_TARGET_PACKAGE)

                val broadcast = Intent(action)
                    .putExtra(EXTRA_PACKAGE_NAME, packageName)
                    .putExtra(EXTRA_AUDIO_SESSION, sessionId)
                if (targetPackage != null) {
                    broadcast.setPackage(targetPackage)
                }

                val senderUid = Process.myUid()
                val senderIsolated = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && Process.isIsolated()
                sendBroadcast(broadcast)
                Log.i(
                    TAG,
                    "test_broadcast_sent=true action=$action sessionId=$sessionId " +
                        "targetPackage=${targetPackage ?: "none"} " +
                        "senderUid=$senderUid senderIsolated=$senderIsolated"
                )

                message.replyTo?.send(
                    Message.obtain(null, MSG_SESSION_EVENT_SENT, sessionId, senderUid).apply {
                        setData(
                            Bundle().apply {
                                putBoolean(KEY_SENDER_ISOLATED, senderIsolated)
                            }
                        )
                    }
                )
            }
        }
    )

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    companion object {
        const val MSG_SEND_SESSION_EVENT = 1
        const val MSG_SESSION_EVENT_SENT = 2
        const val KEY_ACTION = "action"
        const val KEY_SESSION_ID = "session_id"
        const val KEY_TARGET_PACKAGE = "target_package"
        const val KEY_SENDER_ISOLATED = "sender_isolated"
        const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
        const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
        private const val TAG = "OSFX-IsolatedProbeSender"
    }
}
