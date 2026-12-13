package com.outersonic.app.audio.external

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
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
 * Measures the app-visible PackageManager candidate order for the platform session actions.
 *
 * This is not a privileged system-server query and does not prove which receiver AOSP selects.
 * The probe is enabled only while querying, then returned to its manifest-disabled default.
 * No OPEN/CLOSE broadcast is sent and no AudioEffect instance is created.
 */
@RunWith(AndroidJUnit4::class)
class AudioEffectReceiverOrderProbeInstrumentedTest {

    @Test
    fun probeIsExcludedByDefaultAndOrderedCandidatesAreRecordedWhenTemporarilyEnabled() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packageManager = context.packageManager
        val component = ComponentName(
            context,
            AudioEffectControlSessionProbeReceiver::class.java
        )

        // Reset any stale instrumentation state before asserting the manifest default.
        packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP
        )

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            packageManager.getComponentEnabledSetting(component)
        )
        assertFalse(receiverInfo(packageManager, component).enabled)
        assertFalse(
            queryReceivers(packageManager, ACTION_OPEN).any { it.isProbe(context.packageName) }
        )
        logPermissionDefinition(packageManager)

        try {
            packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            val enabledInfo = receiverInfo(packageManager, component)
            assertTrue(enabledInfo.enabled)
            assertEquals(RECEIVER_PERMISSION, enabledInfo.permission)

            val appHasReceiverPermission =
                context.checkSelfPermission(RECEIVER_PERMISSION) == PackageManager.PERMISSION_GRANTED
            Log.i(
                TAG,
                "probe_component_enabled=true receiver_permission=$RECEIVER_PERMISSION " +
                    "app_has_receiver_permission=$appHasReceiverPermission"
            )

            listOf(ACTION_OPEN, ACTION_CLOSE).forEach { action ->
                val candidates = queryReceivers(packageManager, action)
                val probeIndex = candidates.indexOfFirst { it.isProbe(context.packageName) }

                // A receiver requiring a signature|privileged permission can be filtered
                // out of the app's own PackageManager query when the app does not hold it.
                // Do not treat that as proof about the privileged system-server query.
                if (probeIndex < 0) {
                    Log.i(
                        TAG,
                        "action=$action probe_not_app_visible=true " +
                            "likely_reason=receiver_permission_or_package_visibility_filter " +
                            "app_has_receiver_permission=$appHasReceiverPermission"
                    )
                }

                candidates.forEachIndexed { index, resolveInfo ->
                    val receiver = resolveInfo.activityInfo
                    Log.i(
                        TAG,
                        "action=$action order=$index " +
                            "receiver=${receiver.packageName}/${receiver.name} " +
                            "priority=${resolveInfo.priority} " +
                            "exported=${receiver.exported} " +
                            "permission=${receiver.permission ?: "none"}"
                    )
                }

                val first = candidates.firstOrNull()?.activityInfo
                Log.i(
                    TAG,
                    "action=$action app_visible_first_candidate=" +
                        (first?.let { "${it.packageName}/${it.name}" } ?: "none") +
                        " probe_index=${if (probeIndex >= 0) probeIndex else "not-visible"} " +
                        "candidate_count=${candidates.size}"
                )
            }
        } finally {
            packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP
            )
        }

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            packageManager.getComponentEnabledSetting(component)
        )
        assertFalse(receiverInfo(packageManager, component).enabled)
        assertFalse(
            queryReceivers(packageManager, ACTION_OPEN).any { it.isProbe(context.packageName) }
        )
        Log.i(TAG, "probe_restored_to_manifest_default_disabled=true broadcasts_sent=0")
    }

    private fun ResolveInfo.isProbe(packageName: String): Boolean =
        activityInfo?.let {
            it.packageName == packageName &&
                it.name == AudioEffectControlSessionProbeReceiver::class.java.name
        } == true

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

    @Suppress("DEPRECATION")
    private fun receiverInfo(
        packageManager: PackageManager,
        component: ComponentName
    ) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getReceiverInfo(
            component,
            PackageManager.ComponentInfoFlags.of(
                PackageManager.MATCH_DISABLED_COMPONENTS.toLong()
            )
        )
    } else {
        packageManager.getReceiverInfo(
            component,
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
    }

    @Suppress("DEPRECATION")
    private fun logPermissionDefinition(packageManager: PackageManager) {
        val permissionInfo = try {
            packageManager.getPermissionInfo(RECEIVER_PERMISSION, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        if (permissionInfo == null) {
            Log.i(
                TAG,
                "receiver_permission_definition=not_declared_on_this_platform " +
                    "permission=$RECEIVER_PERMISSION"
            )
        } else {
            Log.i(
                TAG,
                "receiver_permission_definition=present " +
                    "permission=$RECEIVER_PERMISSION " +
                    "protectionLevel=0x${permissionInfo.protectionLevel.toString(16)}"
            )
        }
    }

    private companion object {
        const val TAG = "OSFX-ReceiverOrderTest"
        const val RECEIVER_PERMISSION = "android.permission.MODIFY_DEFAULT_AUDIO_EFFECTS"
        const val ACTION_OPEN = "android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION"
        const val ACTION_CLOSE = "android.media.action.CLOSE_AUDIO_EFFECT_CONTROL_SESSION"
    }
}
