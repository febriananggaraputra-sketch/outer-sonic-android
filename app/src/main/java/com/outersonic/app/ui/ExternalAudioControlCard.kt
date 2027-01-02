package com.outersonic.app.ui

import android.Manifest
import android.os.Build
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outersonic.app.R
import com.outersonic.app.BuildConfig
import com.outersonic.app.account.PremiumMembershipStatus
import com.outersonic.app.audio.EqualizerPreset
import com.outersonic.app.audio.PresetTier
import com.outersonic.app.audio.external.ExternalAudioAccess
import com.outersonic.app.audio.external.ExternalAudioEffectService
import com.outersonic.app.audio.external.ExternalAudioStatusHub
import com.outersonic.app.audio.external.canToggleGlobalOutputEqualizer
import com.outersonic.app.audio.external.externalAudioServiceStatusLabel
import com.outersonic.app.audio.external.LegacyGlobalEqualizerState
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.ContextualHelpButton
import com.outersonic.app.ui.theme.SonicGlassPanel
import java.util.Locale

@Composable
fun ExternalAudioControlCard(
    membershipStatus: PremiumMembershipStatus = PremiumMembershipStatus.FREE,
    isDevelopmentBuild: Boolean = BuildConfig.DEBUG,
    compact: Boolean = false
) {
    val context = LocalContext.current
    var status by remember { mutableStateOf(ExternalAudioStatusHub.current) }
    var accessHint by remember { mutableStateOf<String?>(null) }
    val selectableExternalPresets = remember(membershipStatus, isDevelopmentBuild) {
        externalAudioPresetOptions(membershipStatus, isDevelopmentBuild)
    }
    var selectedPresetId by remember(context, membershipStatus, isDevelopmentBuild) {
        mutableStateOf(
            resolveExternalAudioPresetId(
                preferredPresetId = ExternalAudioEffectService.getPreferredPresetId(context),
                membershipStatus = membershipStatus,
                isDevelopmentBuild = isDevelopmentBuild
            )
        )
    }
    var presetMenuExpanded by remember { mutableStateOf(false) }
    var detailsExpanded by rememberSaveable(compact) { mutableStateOf(!compact) }
    val freePresets = selectableExternalPresets.filter { it.isSelectable }
    val selectedPreset = selectableExternalPresets.firstOrNull { it.id == selectedPresetId } ?: freePresets.first()
    val serviceStartFailedMessage = stringResource(R.string.external_audio_service_start_failed)

    fun startGlobalOutput() {
        ExternalAudioEffectService.ensureNotificationChannel(context)
        val notificationsVisible =
            ExternalAudioAccess.hasNotificationPermission(context) &&
                ExternalAudioAccess.areExternalAudioNotificationsEnabled(context)
        runCatching {
            // Read the latest shared Studio selection: this Composable may have been
            // composed before the user selected an OS ULTRA recipe in Studio.
            val preferredPresetId = resolveExternalAudioPresetId(
                preferredPresetId = ExternalAudioEffectService.getPreferredPresetId(context),
                membershipStatus = membershipStatus,
                isDevelopmentBuild = isDevelopmentBuild
            )
            selectedPresetId = preferredPresetId
            // Android permits a user-started foreground service without POST_NOTIFICATIONS.
            // Do not let notification visibility prevent an explicit EQ start attempt.
            ExternalAudioEffectService.startGlobalOutputEqualizer(context, preferredPresetId)
            accessHint = if (notificationsVisible) {
                null
            } else {
                "EQ start requested. Notifications are disabled, so shade controls may be hidden; use this card to retry or turn it off."
            }
        }.onFailure {
            accessHint = serviceStartFailedMessage + " (" + it.javaClass.simpleName + ")"
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Keep the user's explicit EQ start request even when permission is denied.
        // Android may still run the foreground service, but hide its notification
        // from the notification shade until the user enables notifications.
        startGlobalOutput()
    }
    val notificationSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val notificationsVisible =
            ExternalAudioAccess.hasNotificationPermission(context) &&
                ExternalAudioAccess.areExternalAudioNotificationsEnabled(context)
        accessHint = if (notificationsVisible) {
            if (status.serviceRunning) {
                // Re-post an unchanged foreground notification after Android
                // permission/channel settings have been re-enabled.
                ExternalAudioEffectService.sendAction(
                    context,
                    ExternalAudioEffectService.ACTION_REFRESH
                )
            }
            null
        } else {
            "Android still blocks Outer Sonic notifications. Enable app notifications and the External Audio channel in system settings."
        }
    }

    fun requestGlobalOutputStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ExternalAudioAccess.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startGlobalOutput()
        }
    }

    DisposableEffect(context) {
        val observation = ExternalAudioStatusHub.observe { latest -> status = latest }
        onDispose { observation.close() }
    }
    val serviceSelectedPresetLabel = status.appAudioSessionEqualizers.firstOrNull {
        it.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED || it.state == LegacyGlobalEqualizerState.BYPASSED
    }?.presetLabel ?: status.globalOutputEqualizer.presetLabel
    LaunchedEffect(serviceSelectedPresetLabel) {
        val reflectedPreset = selectableExternalPresets.firstOrNull { it.label == serviceSelectedPresetLabel }
        if (reflectedPreset != null) selectedPresetId = reflectedPreset.id
    }

    val globalStatus = status.globalOutputEqualizer
    val sessionEffect = status.appAudioSessionEqualizers.firstOrNull {
        it.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
            it.state == LegacyGlobalEqualizerState.BYPASSED
    }
    val globalStateLabel = when {
        sessionEffect != null && sessionEffect.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ->
            "${sessionEffect.appLabel} app-session EQ attached"
        sessionEffect != null && sessionEffect.state == LegacyGlobalEqualizerState.BYPASSED ->
            "${sessionEffect.appLabel} app-session EQ bypassed"
        status.appAudioSessionEqualizers.isNotEmpty() ->
            status.appAudioSessionEqualizers.first().message
        else -> when (globalStatus.state) {
            LegacyGlobalEqualizerState.NOT_ATTEMPTED -> "Not started"
            LegacyGlobalEqualizerState.CONTROL_ACQUIRED -> "Global EQ control acquired · path not verified"
            LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED -> "Global EQ control not acquired"
            LegacyGlobalEqualizerState.CONTROL_LOST -> "Global EQ control lost"
            LegacyGlobalEqualizerState.BYPASSED -> "Global EQ bypassed"
            LegacyGlobalEqualizerState.UNSUPPORTED -> "Unsupported by this audio stack"
            LegacyGlobalEqualizerState.ERROR -> "External EQ error"
            LegacyGlobalEqualizerState.CLOSED -> "Released"
        }
    }
    val activeExternalSource = status.externalMediaSessions.firstOrNull { it.isActive }
    val appSessionEffectSeenForActiveSource = activeExternalSource != null &&
        status.appAudioSessionEqualizers.any { it.packageName == activeExternalSource.packageName }
    val globalModeAvailable = canToggleGlobalOutputEqualizer(status)
    // The persisted service intent is authoritative if a native control callback
    // arrives late and temporarily reports ownership after the user pressed Bypass.
    val globalEqBypassed = status.bypassed || if (sessionEffect != null) {
        sessionEffect.state == LegacyGlobalEqualizerState.BYPASSED
    } else {
        globalStatus.state == LegacyGlobalEqualizerState.BYPASSED
    }
    val statusLabel = externalAudioServiceStatusLabel(status)
    val showNotificationSettings = ExternalAudioAccess.shouldShowNotificationSettings(
        serviceRunning = status.serviceRunning,
        hasNotificationPermission = ExternalAudioAccess.hasNotificationPermission(context),
        notificationsEnabled = ExternalAudioAccess.areExternalAudioNotificationsEnabled(context)
    )

    SonicGlassPanel(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    "EXTERNAL AUDIO",
                    color = SonicColors.electricCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                ContextualHelpButton(
                    title = "External Audio",
                    message = "External Audio is an experimental Android output-effect route. Availability and audible behavior depend on Android, OEM firmware, the audio-effects stack and the active player route. A running service or acquired native effect control does not prove that an external app's audio is being processed. Media-session detection is metadata only. Use the Internal Player for Outer Sonic's supported PCM16 DSP path. Resume reapplies the selected preset. Bypass restores the native EQ values captured when the controller opened and is not guaranteed to be flat. Turn Off releases the effect and stops the service.",
                    testTag = "contextual_help_external_audio"
                )
            }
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

        if (selectedPreset.tier == PresetTier.PREMIUM) {
            Text(
                text = "OS ULTRA's combined tonal response is mapped to the device's native EQ bands for external apps. Spatial widening/reflection remains exclusive to Internal Player.",
                color = SonicColors.textSecondary,
                fontSize = 10.sp
            )
        }
        if (status.serviceRunning && globalEqBypassed) {
            Text(
                text = "Bypass is active: Free and OS ULTRA presets are queued and will take effect after Resume.",
                color = SonicColors.textSecondary,
                fontSize = 10.sp
            )
            Text(
                text = "Resume reapplies the selected preset. Bypass restores the native EQ values captured when the controller opened; it is not a guaranteed flat response.",
                color = SonicColors.textSecondary,
                fontSize = 10.sp
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { presetMenuExpanded = true },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    if (selectedPreset.tier == PresetTier.PREMIUM) "OS ULTRA · ${selectedPreset.label}" else selectedPreset.label,
                    maxLines = 1
                )
            }
            DropdownMenu(
                expanded = presetMenuExpanded,
                onDismissRequest = { presetMenuExpanded = false }
            ) {
                selectableExternalPresets.forEach { preset ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (preset.tier == PresetTier.PREMIUM) {
                                    "OS ULTRA · ${preset.label}"
                                } else {
                                    preset.label
                                }
                            )
                        },
                        onClick = {
                            selectedPresetId = preset.id
                            presetMenuExpanded = false
                            ExternalAudioEffectService.selectPresetForExternalAudio(context, preset.id)
                        }
                    )
                }
            }
        }

        if (activeExternalSource != null && !appSessionEffectSeenForActiveSource) {
            Text(
                text = "${activeExternalSource.appLabel} terdeteksi sedang memutar audio, tetapi ID audio-session untuk efek EQ belum diterima. Jalur global masih bergantung pada dukungan perangkat.",
                color = SonicColors.textSecondary,
                fontSize = 10.sp
            )
        }

        status.appAudioSessionEqualizers.forEach { effect ->
            Text(
                text = "${effect.appLabel}: ${effect.state.name.replace('_', ' ')}",
                color = SonicColors.turquoise,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            val effectHasActionableDiagnostic =
                effect.state == LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED ||
                    effect.state == LegacyGlobalEqualizerState.CONTROL_LOST ||
                    effect.state == LegacyGlobalEqualizerState.UNSUPPORTED ||
                    effect.state == LegacyGlobalEqualizerState.ERROR
            if (!compact || detailsExpanded || effectHasActionableDiagnostic) {
                Text(
                    text = effect.message,
                    color = SonicColors.textSecondary,
                    fontSize = 10.sp
                )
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = ::requestGlobalOutputStart,
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SonicColors.electricCyan,
                            contentColor = SonicColors.background
                        )
                    ) {
                        Text("Retry Global EQ")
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
        val globalStatusHasActionableDiagnostic =
            globalStatus.state == LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED ||
                globalStatus.state == LegacyGlobalEqualizerState.CONTROL_LOST ||
                globalStatus.state == LegacyGlobalEqualizerState.UNSUPPORTED ||
                globalStatus.state == LegacyGlobalEqualizerState.ERROR
        if ((!compact || detailsExpanded || globalStatusHasActionableDiagnostic) &&
            (status.appAudioSessionEqualizers.isEmpty() ||
                globalStatus.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED ||
                globalStatusHasActionableDiagnostic)
        ) {
            Text(
                globalStatus.message,
                color = SonicColors.textSecondary,
                fontSize = 10.sp
            )
        }
        if (globalStatus.bandCount > 0 && globalStatus.nativeBandCentersHz.size == globalStatus.bandCount) {
            Text(
                text = "Native EQ · ${globalStatus.bandCount} bands · readback ${globalStatus.readableBandCount}/${globalStatus.bandCount} · ${globalStatus.matchingBandCount} matched",
                color = SonicColors.turquoise,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (!compact || detailsExpanded) {
                Text(
                    text = "Native centers: ${globalStatus.nativeBandCentersHz.joinToString(" / ")} Hz",
                    color = SonicColors.textSecondary,
                    fontSize = 10.sp
                )
                val minimumLevel = globalStatus.nativeMinimumLevelMillibels
                val maximumLevel = globalStatus.nativeMaximumLevelMillibels
                if (minimumLevel != null && maximumLevel != null) {
                    Text(
                        text = "Native range: ${formatNativeMillibels(minimumLevel)} to ${formatNativeMillibels(maximumLevel)}",
                        color = SonicColors.textSecondary,
                        fontSize = 10.sp
                    )
                }
                val expectedLabel = if (globalStatus.isOriginalNativeState) {
                    "Restored native baseline"
                } else {
                    "Expected mapped levels"
                }
                if (globalStatus.expectedBandLevelsMillibels.size == globalStatus.bandCount) {
                    Text(
                        text = expectedLabel + ": " + globalStatus.nativeBandCentersHz.zip(globalStatus.expectedBandLevelsMillibels)
                            .joinToString(" · ") { (frequency, level) ->
                                "${frequency} Hz ${formatNativeMillibels(level.toInt())}"
                            },
                        color = SonicColors.textSecondary,
                        fontSize = 10.sp
                    )
                }
                if (globalStatus.readBackBandLevelsMillibels.size == globalStatus.bandCount) {
                    Text(
                        text = "Native readback: " + globalStatus.nativeBandCentersHz.indices.joinToString(" · ") { index ->
                            val level = globalStatus.readBackBandLevelsMillibels[index]
                            "${globalStatus.nativeBandCentersHz[index]} Hz ${level?.let { formatNativeMillibels(it.toInt()) } ?: "n/a"}"
                        },
                        color = SonicColors.textSecondary,
                        fontSize = 10.sp
                    )
                    Text(
                        text = "Readback match: ${globalStatus.matchingBandCount}/${globalStatus.bandCount} matched · ${globalStatus.readableBandCount}/${globalStatus.bandCount} readable",
                        color = SonicColors.textSecondary,
                        fontSize = 10.sp
                    )
                }
                if (!globalStatus.isOriginalNativeState &&
                    globalStatus.state == LegacyGlobalEqualizerState.CONTROL_ACQUIRED &&
                    globalStatus.positiveGainOffsetDb > 0.01f
                ) {
                    Text(
                        text = "Headroom offset: ${formatNativeDb(-globalStatus.positiveGainOffsetDb)} dB. Positive peaks are shifted down because native EQ has no independent preamp.",
                        color = SonicColors.textSecondary,
                        fontSize = 10.sp
                    )
                }
                if (globalStatus.state == LegacyGlobalEqualizerState.BYPASSED || status.bypassed) {
                    Text(
                        text = "Bypass restores the captured native EQ baseline; it does not guarantee flat response.",
                        color = SonicColors.textSecondary,
                        fontSize = 10.sp
                    )
                }
            }
        }
        accessHint?.let { hint ->
            Text(text = hint, color = SonicColors.turquoise, fontSize = 11.sp)
        }
        if (showNotificationSettings) {
            Text(
                text = "External Audio is running, but Android is hiding its notification. Allow Outer Sonic notifications to show the persistent status and controls.",
                color = SonicColors.textSecondary,
                fontSize = 10.sp
            )
            OutlinedButton(
                onClick = {
                    notificationSettingsLauncher.launch(
                        ExternalAudioAccess.externalAudioChannelNotificationSettingsIntent(context)
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("outer_sonic_notification_settings")
            ) {
                Text("OPEN NOTIFICATION SETTINGS")
            }
        }
        if (compact) {
            OutlinedButton(
                onClick = { detailsExpanded = !detailsExpanded },
                modifier = Modifier.fillMaxWidth().testTag("outer_sonic_external_audio_details_toggle")
            ) {
                Text(if (detailsExpanded) "Less details" else "More details")
            }
        }
    }
}


private fun formatNativeMillibels(levelMillibels: Int): String =
    "${formatNativeDb(levelMillibels / 100f)} dB"

private fun formatNativeDb(levelDb: Float): String =
    String.format(Locale.US, "%+.1f", levelDb)
