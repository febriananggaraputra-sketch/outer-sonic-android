package com.outersonic.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outersonic.app.R
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.external.ExternalAudioAccess
import com.outersonic.app.audio.external.ExternalAudioEffectService
import com.outersonic.app.audio.external.ExternalAudioStatusHub
import com.outersonic.app.audio.external.ExternalMediaDetectionState
import com.outersonic.app.audio.external.LegacyGlobalEqualizerState
import com.outersonic.app.audio.external.summarizeExternalMediaDetection
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicGlassPanel

@Composable
fun ExternalAudioControlCard() {
    val context = LocalContext.current
    var status by remember { mutableStateOf(ExternalAudioStatusHub.current) }
    var accessHint by remember { mutableStateOf<String?>(null) }
    var startGlobalAfterPermission by remember { mutableStateOf(false) }
    var selectedPresetId by remember { mutableStateOf("balanced-daily") }
    var presetMenuExpanded by remember { mutableStateOf(false) }
    val freePresets = remember { EqualizerPreset.entries.filter { it.isSelectable } }
    val selectedPreset = freePresets.firstOrNull { it.id == selectedPresetId } ?: freePresets.first()
    val enableAppNotificationsMessage = stringResource(R.string.external_audio_enable_app_notifications)
    val serviceStartFailedMessage = stringResource(R.string.external_audio_service_start_failed)
    val notificationPermissionRequiredMessage = stringResource(
        R.string.external_audio_notification_permission_required
    )

    fun refreshAccess() {
        val listenerAccess = ExternalAudioAccess.hasNotificationListenerAccess(context)
        val latest = ExternalAudioStatusHub.current
        ExternalAudioStatusHub.setMediaListenerState(
            accessGranted = listenerAccess,
            connected = latest.mediaListenerConnected && listenerAccess
        )
        status = ExternalAudioStatusHub.current
    }

    fun startService(globalPresetId: String? = null) {
        ExternalAudioEffectService.ensureNotificationChannel(context)
        if (!ExternalAudioAccess.areExternalAudioNotificationsEnabled(context)) {
            accessHint = enableAppNotificationsMessage
            runCatching {
                context.startActivity(ExternalAudioAccess.appNotificationSettingsIntent(context))
            }
            return
        }
        runCatching {
            if (globalPresetId == null) ExternalAudioEffectService.start(context)
            else ExternalAudioEffectService.startGlobalOutputEqualizer(context, globalPresetId)
            accessHint = null
        }.onFailure {
            accessHint = serviceStartFailedMessage + " (" + it.javaClass.simpleName + ")"
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (startGlobalAfterPermission) startService(selectedPreset.id) else startService()
        } else {
            accessHint = notificationPermissionRequiredMessage
        }
        startGlobalAfterPermission = false
    }

    fun requestServiceStart(globalEq: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            !ExternalAudioAccess.hasNotificationPermission(context)
        ) {
            startGlobalAfterPermission = globalEq
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startService(if (globalEq) selectedPreset.id else null)
        }
    }

    DisposableEffect(context) {
        val observation = ExternalAudioStatusHub.observe { latest -> status = latest }
        refreshAccess()
        onDispose { observation.close() }
    }

    val globalStatus = status.globalOutputEqualizer
    val globalStateLabel = when (globalStatus.state) {
        LegacyGlobalEqualizerState.NOT_ATTEMPTED -> "Not started"
        LegacyGlobalEqualizerState.CONTROL_ACQUIRED -> "Control acquired · ${globalStatus.bandCount} native bands"
        LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED -> "Control not acquired"
        LegacyGlobalEqualizerState.CONTROL_LOST -> "Control lost"
        LegacyGlobalEqualizerState.BYPASSED -> "Bypassed · original EQ restored"
        LegacyGlobalEqualizerState.UNSUPPORTED -> "Unsupported by this audio stack"
        LegacyGlobalEqualizerState.ERROR -> "Error"
        LegacyGlobalEqualizerState.CLOSED -> "Released"
    }
    val globalModeAvailable =
        globalStatus.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            globalStatus.state == LegacyGlobalEqualizerState.BYPASSED

    SonicGlassPanel(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "EXTERNAL AUDIO CONTROL",
            color = SonicColors.electricCyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = if (status.serviceRunning) "SERVICE RUNNING" else "SERVICE STOPPED",
                color = if (status.serviceRunning) SonicColors.turquoise else SonicColors.textSecondary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (status.bypassed) "BYPASSED" else "NOT VERIFIED",
                color = SonicColors.textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        val mediaSummary = summarizeExternalMediaDetection(status)
        val sourceText = when (mediaSummary.state) {
            ExternalMediaDetectionState.ACCESS_REQUIRED ->
                stringResource(R.string.external_audio_media_access_required)
            ExternalMediaDetectionState.LISTENER_DISCONNECTED ->
                stringResource(R.string.external_audio_media_listener_disconnected)
            ExternalMediaDetectionState.SOURCE_AVAILABLE ->
                "${mediaSummary.appLabel} · ${mediaSummary.playbackState.displayLabel}"
            ExternalMediaDetectionState.SOURCE_LABEL_UNAVAILABLE ->
                stringResource(R.string.external_audio_media_source_unavailable)
            ExternalMediaDetectionState.INTERNAL_PLAYER_ONLY ->
                stringResource(R.string.external_audio_internal_player_active)
            ExternalMediaDetectionState.NO_ACTIVE_MEDIA_SESSION ->
                stringResource(R.string.external_audio_no_active_media_session)
        }
        Text("Media app: " + sourceText, color = SonicColors.textPrimary)
        Text("Legacy global output EQ: $globalStateLabel", color = SonicColors.textPrimary)
        if (globalStatus.presetLabel != null) {
            Text(
                "Applied test preset: ${globalStatus.presetLabel} · relative curve offset: ${"%.1f".format(globalStatus.positiveGainOffsetDb)} dB",
                color = SonicColors.textSecondary,
                fontSize = 11.sp
            )
        }
        Text("Output route: Not confirmed", color = SonicColors.textSecondary, fontSize = 12.sp)
        Text("Signal path: Not verified", color = SonicColors.textSecondary, fontSize = 12.sp)
        Text(globalStatus.message, color = SonicColors.textSecondary, fontSize = 11.sp)
        Text(
            stringResource(R.string.external_audio_global_eq_warning),
            color = SonicColors.textSecondary,
            fontSize = 11.sp
        )
        Text(
            stringResource(R.string.external_audio_global_eq_unverified),
            color = SonicColors.textSecondary,
            fontSize = 11.sp
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { presetMenuExpanded = true },
                modifier = Modifier.weight(1f)
            ) {
                Text("Test preset: ${selectedPreset.label}")
            }
            DropdownMenu(expanded = presetMenuExpanded, onDismissRequest = { presetMenuExpanded = false }) {
                freePresets.forEach { preset ->
                    DropdownMenuItem(
                        text = { Text(preset.label) },
                        onClick = {
                            selectedPresetId = preset.id
                            presetMenuExpanded = false
                            if (globalModeAvailable) {
                                ExternalAudioEffectService.applyGlobalPreset(context, preset.id)
                            }
                        }
                    )
                }
            }
        }

        Button(
            onClick = { requestServiceStart(globalEq = true) },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SonicColors.electricCyan,
                contentColor = SonicColors.background
            )
        ) {
            Text(
                if (globalModeAvailable) "Restart Experimental Global EQ"
                else "Try Experimental Global Output EQ",
                fontWeight = FontWeight.Bold
            )
        }

        if (mediaSummary.state == ExternalMediaDetectionState.ACCESS_REQUIRED ||
            mediaSummary.state == ExternalMediaDetectionState.LISTENER_DISCONNECTED
        ) {
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(ExternalAudioAccess.notificationListenerSettingsIntent())
                    }.onFailure {
                        accessHint = "Android notification-listener settings could not be opened."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        if (mediaSummary.state == ExternalMediaDetectionState.ACCESS_REQUIRED) {
                            R.string.external_audio_enable_media_detection
                        } else {
                            R.string.external_audio_open_media_access_settings
                        }
                    )
                )
            }
            OutlinedButton(onClick = ::refreshAccess, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.external_audio_refresh_access_status))
            }
        }

        if (status.serviceRunning) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        ExternalAudioEffectService.sendAction(
                            context,
                            if (status.bypassed) ExternalAudioEffectService.ACTION_RESUME
                            else ExternalAudioEffectService.ACTION_BYPASS
                        )
                    },
                    modifier = Modifier.weight(1f).height(46.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SonicColors.electricCyan,
                        contentColor = SonicColors.background
                    )
                ) {
                    Text(if (status.bypassed) "Resume" else "Bypass")
                }
                OutlinedButton(
                    onClick = {
                        ExternalAudioEffectService.sendAction(context, ExternalAudioEffectService.ACTION_STOP)
                    },
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Turn Off")
                }
            }
            OutlinedButton(
                onClick = {
                    ExternalAudioEffectService.sendAction(context, ExternalAudioEffectService.ACTION_REFRESH)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Restore notification controls")
            }
        } else {
            Text(
                "The status notification appears after a user-started service is enabled and notification access is granted.",
                color = SonicColors.textSecondary,
                fontSize = 11.sp
            )
            OutlinedButton(
                onClick = { requestServiceStart(globalEq = false) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Start status service only")
            }
        }

        accessHint?.let { hint ->
            Text(text = hint, color = SonicColors.turquoise, fontSize = 11.sp)
        }
    }
}
