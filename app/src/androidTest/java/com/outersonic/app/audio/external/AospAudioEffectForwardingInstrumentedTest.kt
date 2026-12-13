package com.outersonic.app.audio.external

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.os.UserHandle
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.outersonic.app.audio.external.debug.AudioEffectControlSessionProbeReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Emulator-only verification of the AOSP AudioService -> MusicFxHelper forwarding path.
 *
 * A synthetic session announcement is sent by the shell UID. The MusicFX control-panel receiver
 * is disabled only for the test window so the system helper can select the debug probe. Both
 * changed component states are restored in finally. No AudioEffect is created or attached and no
 * audible audio is processed. This does not claim that any third-party player emits the contract.
 */
@RunWith(AndroidJUnit4::class)
class AospAudioEffectForwardingInstrumentedTest {

    @Test
    fun systemForwarderCanReachProbeWhileDirectShellBroadcastIsDenied() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val packageManager = context.packageManager
        val userId = UserHandle.myUserId()
        val probeComponent = ComponentName(
            context,
            AudioEffectControlSessionProbeReceiver::class.java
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

        var openMayHaveBeenForwarded = false
        var failure: Throwable? = null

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

            // The activity-manager shell command runs as UID 2000, not system_server.
            val shellIdentity = executeShell("id")
            Log.i(TAG, "test_sender_identity=$shellIdentity")
            assertTrue(
                "Expected the instrumentation shell command to run as shell UID",
                shellIdentity.contains("uid=2000")
            )

            packageManager.setComponentEnabledSetting(
                probeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            val disableMusicFxOutput = setComponentState(
                musicFxComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                userId
            )
            assertTrue(
                "Could not isolate the system receiver selection for this emulator test: $disableMusicFxOutput",
                disableMusicFxOutput.contains("disabled-user")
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

            // A direct shell -> app broadcast must be blocked by the receiver-level permission.
            executeShell("logcat -c")
            val directResult = sendSessionBroadcast(
                action = ACTION_OPEN,
                sessionId = sessionId,
                userId = userId,
                targetPackage = context.packageName
            )
            Log.i(TAG, "direct_targeted_broadcast_result=$directResult")
            val directLogs = executeShell("logcat -d -s $PROBE_LOG_TAG:I")
            assertFalse(
                "The shell sender must not reach the protected receiver directly",
                directLogs.contains("sessionId=$sessionId")
            )

            // The same shell-origin event, without a target package, reaches AudioService.
            // MusicFxHelper selects the now-first probe and forwards it from system_server.
            executeShell("logcat -c")
            openMayHaveBeenForwarded = true
            val openResult = sendSessionBroadcast(
                action = ACTION_OPEN,
                sessionId = sessionId,
                userId = userId,
                targetPackage = null
            )
            Log.i(TAG, "system_forwarded_open_broadcast_result=$openResult")
            val openEvent = awaitProbeEvent(ACTION_OPEN, sessionId)
            assertTrue(openEvent.contains("sourcePackageExtra=$SHELL_PACKAGE"))
            assertFalse(
                "The received event must not identify the shell UID as the forwarding sender",
                openEvent.contains("osSenderUid=2000")
            )
            Log.i(TAG, "system_forwarded_open_observed=$openEvent")

            val closeResult = sendSessionBroadcast(
                action = ACTION_CLOSE,
                sessionId = sessionId,
                userId = userId,
                targetPackage = null
            )
            Log.i(TAG, "system_forwarded_close_broadcast_result=$closeResult")
            val closeEvent = awaitProbeEvent(ACTION_CLOSE, sessionId)
            assertTrue(closeEvent.contains("sourcePackageExtra=$SHELL_PACKAGE"))
            assertFalse(closeEvent.contains("osSenderUid=2000"))
            Log.i(TAG, "system_forwarded_close_observed=$closeEvent")
            openMayHaveBeenForwarded = false
        } catch (throwable: Throwable) {
            failure = throwable
            throw throwable
        } finally {
            val cleanupErrors = mutableListOf<String>()

            if (openMayHaveBeenForwarded) {
                runCatching {
                    sendSessionBroadcast(
                        action = ACTION_CLOSE,
                        sessionId = sessionId,
                        userId = userId,
                        targetPackage = null
                    )
                }.onFailure {
                    cleanupErrors += "best-effort CLOSE failed: ${it.message}"
                }
            }

            runCatching {
                val output = setComponentState(musicFxComponent, originalMusicFxState, userId)
                Log.i(TAG, "restored_musicfx_component_state=$originalMusicFxState output=$output")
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

    private fun sendSessionBroadcast(
        action: String,
        sessionId: Int,
        userId: Int,
        targetPackage: String?
    ): String {
        val targetArgument = targetPackage?.let { " -p $it" } ?: ""
        return executeShell(
            "am broadcast --user $userId$targetArgument -a $action " +
                "--es $EXTRA_PACKAGE_NAME $SHELL_PACKAGE " +
                "--ei $EXTRA_AUDIO_SESSION $sessionId"
        )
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
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER -> "disable-user"
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> "disable-until-used"
            else -> error("Unsupported component enabled state: $state")
        }
        return executeShell(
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

    private companion object {
        const val TAG = "OSFX-AospForwardTest"
        const val PROBE_LOG_TAG = "OSFX-ReceiverProbe"
        const val MUSIC_FX_PACKAGE = "com.android.musicfx"
        const val MUSIC_FX_RECEIVER_CLASS = "com.android.musicfx.ControlPanelReceiver"
        const val RECEIVER_PERMISSION = "android.permission.MODIFY_DEFAULT_AUDIO_EFFECTS"
        const val SHELL_PACKAGE = "com.android.shell"
        const val EXTRA_PACKAGE_NAME = "android.media.extra.PACKAGE_NAME"
        const val EXTRA_AUDIO_SESSION = "android.media.extra.AUDIO_SESSION"
        const val ACTION_OPEN = "android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION"
        const val ACTION_CLOSE = "android.media.action.CLOSE_AUDIO_EFFECT_CONTROL_SESSION"
        const val EVENT_TIMEOUT_MS = 5_000L
        const val POLL_INTERVAL_MS = 100L
    }
}
