package com.outersonic.app.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.outersonic.app.ui.theme.SonicColors

const val FIRST_RUN_GUIDE_STEP_COUNT = 8

private data class FirstRunGuideStep(
    val title: String,
    val body: String,
    val note: String? = null
)

private val firstRunGuideSteps = listOf(
    FirstRunGuideStep(
        "Welcome to Outer Sonic",
        "Outer Sonic is an Android equalizer with a supported in-app playback path, sound controls, presets and device-aware recommendations. This short tour explains where each feature works and where Android or the device sets limits. You can skip now and replay it later from More.",
        "No permission is requested by this tour."
    ),
    FirstRunGuideStep(
        "Choose an audio output",
        "Open Devices to see output endpoints Android reports, such as the phone speaker, Bluetooth audio or USB audio. An available endpoint is not proof that it is the active playback route. Check the route while a track is playing; device detection alone does not prove DSP is active."
    ),
    FirstRunGuideStep(
        "Understand External Audio controls",
        "External Audio is experimental and depends on Android, firmware, the audio effect stack and the active route. Start Experimental Global EQ is an optional user action. Bypass temporarily suspends the effect, Resume restores it, and Turn Off stops the service. A running service or acquired native control does not prove that a third-party audio signal is being processed."
    ),
    FirstRunGuideStep(
        "Use the Internal Player",
        "The Internal Player is Outer Sonic's fully supported in-app DSP path for supported PCM16 playback. Start a supported track in Studio, then use the EQ and OS ULTRA controls there. Media3 can keep eligible playback running when the app is minimized or the screen is locked, subject to Android and device policies.",
        "The Internal Player does not require Notification Access or notification permission to process its own supported playback."
    ),
    FirstRunGuideStep(
        "Shape your sound with EQ and presets",
        "Choose a built-in preset as a starting point, then adjust Graphic EQ, Parametric EQ and tone controls to suit the recording and output. Make small changes and listen at a comfortable level. Strong boosts can reduce headroom or cause distortion; no preset is a measured calibration for every headset or speaker."
    ),
    FirstRunGuideStep(
        "Explore OS ULTRA",
        "OS ULTRA v1 adds conservative stereo widening and a short side reflection inside the Internal Player. It is not HRTF, Dolby Atmos or discrete multichannel surround. For external apps, the experimental path can map tonal EQ to native EQ bands only; spatial widening and reflection remain exclusive to Internal Player."
    ),
    FirstRunGuideStep(
        "Use AI Pickup recommendations",
        "AI Pickup starts with the output endpoints Android reports. While the Internal Player is playing, Outer Sonic can match a single AudioTrack-routed output to one unique entry in that inventory and select it as the recommendation target. The profile itself is chosen from Android-reported output type and, for Bluetooth, the reported product name—not by analysing the audio signal or measuring the headphones or speaker. Review the conservative starting profile and explicitly apply it; no profile is auto-applied and none is measured calibration."
    ),
    FirstRunGuideStep(
        "Understand media detection and permissions",
        "Notification Access is optional. When enabled, Outer Sonic uses Android's media-session API to read the app identity and playback state associated with active sessions. It deliberately ignores notification payloads, track titles, artists and message text. This is metadata only; it does not place Spotify, YouTube or other external apps on the supported Internal Player DSP path. Internal Player does not need this access. Android notification permission (POST_NOTIFICATIONS) is separate.",
        "On Android 13 and later, POST_NOTIFICATIONS is not required to start a foreground service. If denied, non-exempt notifications—including External Audio's foreground-service notification and its available drawer actions—are hidden from the notification drawer; Android still lists the running service in Task Manager. Internal Player media-session notifications are exempt from this permission change. This tour never opens Settings or requests either permission."
    )
)

@Composable
fun FirstRunGuideDialog(
    stepIndex: Int,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onFinish: () -> Unit
) {
    val safeIndex = stepIndex.coerceIn(0, firstRunGuideSteps.lastIndex)
    val step = firstRunGuideSteps[safeIndex]
    val isLastStep = safeIndex == firstRunGuideSteps.lastIndex

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "OUTER SONIC · QUICK START",
                    color = SonicColors.electricCyan,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    step.title,
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "STEP " + (safeIndex + 1) + " OF " + firstRunGuideSteps.size,
                    color = SonicColors.turquoise,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    step.body,
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
                step.note?.let { note ->
                    Text(
                        note,
                        color = SonicColors.electricCyan,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = if (isLastStep) onFinish else onNext) {
                Text(if (isLastStep) "Finish" else "Next")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (safeIndex > 0) {
                    TextButton(onClick = onBack) {
                        Text("Back")
                    }
                }
                TextButton(onClick = onSkip) {
                    Text("Skip setup")
                }
            }
        },
        containerColor = SonicColors.surfaceElevated,
        titleContentColor = SonicColors.textPrimary,
        textContentColor = SonicColors.textSecondary
    )
}
