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
import com.outersonic.app.audio.external.canToggleGlobalOutputEqualizer
import com.outersonic.app.audio.external.externalAudioServiceStatusLabel
import com.outersonic.app.audio.external.LegacyGlobalEqualizerState
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicGlassPanel

@Composable
fun ExternalAudioControlCard() {
    val context = LocalContext.current
    var status by remember { mutableStateOf(ExternalAudioStatusHub.current) }
    var accessHint by remember { mutableStateOf<String?>(null) }
    var requestGlobalAfterPermission by remember { mutableStateOf(false) }
    var selectedPresetId by remember { mutableStateOf("balanced-daily") }
    var presetMenuExpanded by remember { mutableStateOf(false) }
    val freePresets = remember { EqualizerPreset.entries.filter { it.isSelectable } }
    val selectedPreset = freePresets.firstOrNull { it.id == selectedPresetId } ?: freePresets.first()
    val enableAppNotificationsMessage = stringResource(R.string.external_audio_enable_app_notifications)
    val serviceStartFailedMessage = stringResource(R.string.external_audio_service_start_failed)
    val notificationPermissionRequiredMessage = stringResource(
        R.string.external_audio_notification_permission_required
    )

    fun startGlobalOutput() {
        ExternalAudioEffectService.ensureNotificationChannel(context)
        if (!ExternalAudioAccess.areExternalAudioNotificationsEnabled(context)) {
            accessHint = enableAppNotificationsMessage
            runCatching {
                context.startActivity(ExternalAudioAccess.appNotificationSettingsIntent(context))
            }
            return
        }
        runCatching {
            ExternalAudioEffectService.startGlobalOutputEqualizer(context, selectedPreset.id)
            accessHint = null
        }.onFailure {
            accessHint = serviceStartFailedMessage + " (" + it.javaClass.simpleName + ")"
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && requestGlobalAfterPermission) {
            startGlobalOutput()
        } else if (!granted) {
            accessHint = notificationPermissionRequiredMessage
        }
        requestGlobalAfterPermission = false
    }

    fun requestGlobalOutputStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            !ExternalAudioAccess.hasNotificationPermission(context)
        ) {
            requestGlobalAfterPermission = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startGlobalOutput()
        }
    }

    DisposableEffect(context) {
        val observation = ExternalAudioStatusHub.observe { latest -> status = latest }
        onDispose { observation.close() }
    }

    val globalStatus = status.globalOutputEqualizer
    val globalStateLabel = when (globalStatus.state) {
        LegacyGlobalEqualizerState.NOT_ATTEMPTED -> "Not started"
        LegacyGlobalEqualizerState.CONTROL_ACQUIRED -> "Control acquired · signal path not verified"
        LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED -> "Control not acquired"
        LegacyGlobalEqualizerState.CONTROL_LOST -> "Control lost"
        LegacyGlobalEqualizerState.BYPASSED -> "Bypassed"
        LegacyGlobalEqualizerState.UNSUPPORTED -> "Unsupported by this audio stack"
        LegacyGlobalEqualizerState.ERROR -> "External EQ error"
        LegacyGlobalEqualizerState.CLOSED -> "Released"
    }
    val globalModeAvailable = canToggleGlobalOutputEqualizer(status)
    val globalEqBypassed = globalStatus.state == LegacyGlobalEqualizerState.BYPASSED
    val statusLabel = externalAudioServiceStatusLabel(status)

    SonicGlassPanel(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "EXTERNAL AUDIO",
                color = SonicColors.electricCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Text(
                statusLabel,
                color = if (status.processingPathVerified) {
                    SonicColors.success
                } else {
                    SonicColors.textSecondary
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { presetMenuExpanded = true },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    selectedPreset.label,
                    maxLines = 1
                )
            }
            DropdownMenu(
                expanded = presetMenuExpanded,
                onDismissRequest = { presetMenuExpanded = false }
            ) {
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

        if (status.serviceRunning) {
            if (globalModeAvailable) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            ExternalAudioEffectService.sendAction(
                                context,
                                if (globalEqBypassed) ExternalAudioEffectService.ACTION_RESUME
                                else ExternalAudioEffectService.ACTION_BYPASS
                            )
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SonicColors.electricCyan,
                            contentColor = SonicColors.background
                        )
                    ) {
                        Text(if (globalEqBypassed) "Resume" else "Bypass")
                    }
                    OutlinedButton(
                        onClick = {
                            ExternalAudioEffectService.sendAction(
                                context,
                                ExternalAudioEffectService.ACTION_STOP
                            )
                        },
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Text("Turn Off")
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        ExternalAudioEffectService.sendAction(
                            context,
                            ExternalAudioEffectService.ACTION_STOP
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text("Turn Off")
                }
            }
        } else {
            Button(
                onClick = ::requestGlobalOutputStart,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SonicColors.electricCyan,
                    contentColor = SonicColors.background
                )
            ) {
                Text("Start Experimental Global EQ", fontWeight = FontWeight.Bold)
            }
        }

        Text(
            globalStateLabel,
            color = SonicColors.textSecondary,
            fontSize = 11.sp
        )
        accessHint?.let { hint ->
            Text(text = hint, color = SonicColors.turquoise, fontSize = 11.sp)
        }
    }
}
