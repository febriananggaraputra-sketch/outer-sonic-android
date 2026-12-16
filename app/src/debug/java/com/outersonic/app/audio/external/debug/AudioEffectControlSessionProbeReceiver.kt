package com.outersonic.app.audio.external.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Debug-only observation endpoint for platform audio-effect session announcements.
 *
 * The manifest component is disabled by default. This receiver only writes a bounded
 * diagnostic line to logcat; it does not persist session data, create/attach an AudioEffect,
 * start a service, or alter playback.
 */
class AudioEffectControlSessionProbeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val sourcePackage = intent.getStringExtra(EXTRA_PACKAGE_NAME)
            ?.takeIf(String::isNotBlank)
            ?: "missing"

        val sessionId = if (intent.hasExtra(EXTRA_AUDIO_SESSION)) {
            intent.getIntExtra(EXTRA_AUDIO_SESSION, INVALID_SESSION_ID).toString()
        } else {
            "missing"
        }

        val senderPackage: String?
        val senderUid: Int?
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            senderPackage = sentFromPackage
            senderUid = sentFromUid
        } else {
            senderPackage = null
            senderUid = null
        }

        Log.i(
            TAG,
            "event_observed=true action=${intent.action} " +
                "sourcePackageExtra=$sourcePackage sessionId=$sessionId " +
                "osSenderPackage=${senderPackage ?: "unavailable"} " +
                "osSenderUid=${senderUid ?: "unavailable"}"
        )
    }

    private companion object {
        const val TAG = "OSFX-ReceiverProbe"
        const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
        const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
        const val INVALID_SESSION_ID = Int.MIN_VALUE
    }
}
