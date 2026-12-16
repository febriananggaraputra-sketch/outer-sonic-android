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
import com.outersonic.app.audio.external.ExternalAudioAccess
import com.outersonic.app.audio.external.ExternalAudioEffectService
import com.outersonic.app.audio.external.ExternalAudioStatusHub
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicGlassPanel

@Composable
fun ExternalAudioControlCard() {
    val context = LocalContext.current
    var status by remember { mutableStateOf(ExternalAudioStatusHub.current) }
    var accessHint by remember { mutableStateOf<String?>(null) }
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

    fun startService() {
        ExternalAudioEffectService.ensureNotificationChannel(context)
        if (!ExternalAudioAccess.areExternalAudioNotificationsEnabled(context)) {
            accessHint = enableAppNotificationsMessage
            runCatching {
                context.startActivity(ExternalAudioAccess.appNotificationSettingsIntent(context))
            }
            return
        }
        runCatching {
            ExternalAudioEffectService.start(context)
            accessHint = null
        }.onFailure {
            accessHint = serviceStartFailedMessage +
                " (" + it.javaClass.simpleName + ")"
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startService()
        else accessHint = notificationPermissionRequiredMessage
    }

    DisposableEffect(context) {
        val observation = ExternalAudioStatusHub.observe { latest -> status = latest }
        refreshAccess()
        onDispose { observation.close() }
    }

    SonicGlassPanel(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "EXTERNAL AUDIO CONTROL",
            color = SonicColors.electricCyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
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

        val sourceText = when {
            status.mediaSessionDetected && status.mediaAppLabel != null ->
                status.mediaAppLabel + " · " + status.playbackState.displayLabel
            status.mediaListenerConnected ->
                "No active media session detected"
            status.notificationListenerAccess ->
                "Connecting to Android media sessions"
            else ->
                "Media-app detection is not enabled"
        }
        Text(
            text = "Media app: " + sourceText,
            color = SonicColors.textPrimary
        )
        Text(
            text = "Output route: Not confirmed",
            color = SonicColors.textSecondary,
            fontSize = 12.sp
        )
        Text(
            text = "Signal path: Not verified",
            color = SonicColors.textSecondary,
            fontSize = 12.sp
        )
        Text(
            text = "This is the first service/notification implementation. It stays active across app switches, but external DSP is not attached yet; Spotify, YouTube and other app audio are not changed by this build.",
            color = SonicColors.textSecondary,
            fontSize = 11.sp
        )

        if (!status.notificationListenerAccess) {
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
                Text("Enable media-app detection")
            }
            OutlinedButton(
                onClick = ::refreshAccess,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Refresh media-app access")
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
            OutlinedButton(
                onClick = {
                    ExternalAudioEffectService.sendAction(
                        context,
                        ExternalAudioEffectService.ACTION_REFRESH
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Restore notification controls")
            }
        } else {
            Text(
                "The status notification appears only after you tap Start status service and grant notification access. This is a status control only; it does not process Spotify, YouTube, or other apps.",
                color = SonicColors.textSecondary,
                fontSize = 11.sp
            )
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        !ExternalAudioAccess.hasNotificationPermission(context)
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        startService()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SonicColors.electricCyan,
                    contentColor = SonicColors.background
                )
            ) {
                Text("Start status service", fontWeight = FontWeight.Bold)
            }
        }

        accessHint?.let { hint ->
            Text(
                text = hint,
                color = SonicColors.turquoise,
                fontSize = 11.sp
            )
        }
    }
}
