package com.outersonic.app.audio.external.debug

import android.app.BroadcastOptions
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
 * The instrumentation test uses it to verify that an unprivileged isolated UID cannot directly
 * reach the protected debug probe. It does not emulate system_server, attach AudioEffects, or
 * process playback.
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
                val shareSenderIdentity = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    data.getBoolean(KEY_SHARE_SENDER_IDENTITY, false)

                val broadcast = Intent(action)
                    .putExtra(EXTRA_PACKAGE_NAME, packageName)
                    .putExtra(EXTRA_AUDIO_SESSION, sessionId)
                if (targetPackage != null) {
                    broadcast.setPackage(targetPackage)
                }

                val senderUid = Process.myUid()
                val senderIsolated = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && Process.isIsolated()
                var sendError: String? = null
                try {
                    if (shareSenderIdentity) {
                        val options = BroadcastOptions.makeBasic()
                            .setShareIdentityEnabled(true)
                            .toBundle()
                        sendBroadcast(broadcast, null, options)
                    } else {
                        sendBroadcast(broadcast)
                    }
                } catch (exception: SecurityException) {
                    // Some platform builds throw; others silently filter a receiver protected by
                    // a permission the sender does not hold. Both outcomes must remain observable.
                    sendError = exception.javaClass.simpleName
                }
                Log.i(
                    TAG,
                    "test_broadcast_attempted=true action=$action sessionId=$sessionId " +
                        "targetPackage=${targetPackage ?: "none"} " +
                        "senderUid=$senderUid senderIsolated=$senderIsolated " +
                        "senderIdentityShared=$shareSenderIdentity " +
                        "sendBroadcastSecurityException=${sendError ?: "none"}"
                )

                message.replyTo?.send(
                    Message.obtain(null, MSG_SESSION_EVENT_SENT, sessionId, senderUid).apply {
                        setData(
                            Bundle().apply {
                                putBoolean(KEY_SENDER_ISOLATED, senderIsolated)
                                putBoolean(KEY_SENDER_IDENTITY_SHARED, shareSenderIdentity)
                                putString(KEY_SEND_ERROR, sendError)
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
        const val KEY_SHARE_SENDER_IDENTITY = "share_sender_identity"
        const val KEY_SENDER_ISOLATED = "sender_isolated"
        const val KEY_SENDER_IDENTITY_SHARED = "sender_identity_shared"
        const val KEY_SEND_ERROR = "send_error"
        const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
        const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
        private const val TAG = "OSFX-IsolatedProbeSender"
    }
}
