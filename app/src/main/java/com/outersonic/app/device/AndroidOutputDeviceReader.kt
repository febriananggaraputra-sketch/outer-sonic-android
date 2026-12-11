package com.outersonic.app.device

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * Reads output endpoints exposed by Android at the time of the call.
 *
 * This is an inventory of available outputs, not a guarantee about which
 * endpoint is currently carrying media or whether an audio effect is active.
 */
class AndroidOutputDeviceReader(context: Context) {
    private val audioManager = context.applicationContext
        .getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun readAvailableOutputs(): List<OutputDevice> {
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .asSequence()
            .filterNot { device ->
                device.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX ||
                    device.type == AudioDeviceInfo.TYPE_TELEPHONY
            }
            .map { device ->
                val kind = OutputDeviceKindMapper.fromAndroidType(device.type)
                val reportedName = device.productName.toString().trim()

                OutputDevice(
                    id = device.id,
                    name = reportedName.ifBlank { kind.title },
                    kind = kind,
                    androidType = device.type
                )
            }
            .sortedWith(
                compareBy<OutputDevice> { it.kind.sortOrder }
                    .thenBy { it.name.lowercase() }
            )
            .toList()
    }
}
