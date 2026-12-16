package com.outersonic.app.device

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Reads output endpoints exposed by Android at the time of the call.
 *
 * This is an inventory of available outputs, not a guarantee about which
 * endpoint is currently carrying media or whether an audio effect is active.
 *
 * Some OEM audio services can be unavailable or fail while the framework is
 * starting. Discovery is best-effort and must never prevent the app UI opening.
 */
class AndroidOutputDeviceReader(context: Context) {
    private val audioManager: AudioManager? = runCatching {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }.getOrNull()

    /**
     * Observes Android's output-device inventory and reports a fresh snapshot
     * after the system announces an endpoint was added or removed.
     *
     * Registration is best-effort. If the service is absent or rejects callback
     * registration, the caller still receives the latest readable snapshot and
     * a harmless close handle.
     */
    fun observeAvailableOutputs(
        onOutputsChanged: (List<OutputDevice>) -> Unit
    ): AutoCloseable {
        val manager = audioManager
        if (manager == null) {
            onOutputsChanged(emptyList())
            return AutoCloseable { }
        }

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                onOutputsChanged(readAvailableOutputs())
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                onOutputsChanged(readAvailableOutputs())
            }
        }

        val registered = runCatching {
            manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }.isSuccess

        onOutputsChanged(readAvailableOutputs())

        return AutoCloseable {
            if (registered) {
                runCatching { manager.unregisterAudioDeviceCallback(callback) }
            }
        }
    }

    fun readAvailableOutputs(): List<OutputDevice> {
        val manager = audioManager ?: return emptyList()
        return try {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .asSequence()
                .filterNot { device ->
                    device.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX ||
                        device.type == AudioDeviceInfo.TYPE_TELEPHONY
                }
                .map(OutputDeviceKindMapper::toOutputDevice)
                .sortedWith(
                    compareBy<OutputDevice> { it.kind.sortOrder }
                        .thenBy { it.name.lowercase() }
                )
                .toList()
        } catch (_: RuntimeException) {
            // Audio-device discovery is optional UI metadata; keep the app usable
            // when an OEM service or binder query is temporarily unavailable.
            emptyList()
        }
    }
}
