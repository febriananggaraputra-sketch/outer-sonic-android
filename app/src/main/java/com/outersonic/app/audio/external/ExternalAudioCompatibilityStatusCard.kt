package com.outersonic.app.audio.external

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicGlassPanel
import com.outersonic.app.ui.theme.SonicSectionCaption

/**
 * Summarizes independent public media-session and native effect-controller signals.
 *
 * This is diagnostic status only: neither signal verifies a third-party audio path.
 */
@Composable
fun ExternalAudioCompatibilityStatusCard(
    inventory: SystemAudioEffectInventory? = null,
    modifier: Modifier = Modifier
) {
    var status by remember { mutableStateOf(ExternalAudioStatusHub.current) }
    val capability = projectExternalAudioEffectCapability(status, inventory)
    val signalPathLabel = when (capability.processingAvailability) {
        ExternalAudioProcessingAvailability.UNKNOWN -> "Not checked"
        ExternalAudioProcessingAvailability.NOT_VERIFIED -> "Not verified"
        ExternalAudioProcessingAvailability.VERIFIED -> "Verified"
        ExternalAudioProcessingAvailability.VERIFICATION_FAILED -> "Verification failed"
        ExternalAudioProcessingAvailability.UNSUPPORTED -> "Unsupported"
    }

    DisposableEffect(Unit) {
        val observation = ExternalAudioStatusHub.observe { latest ->
            status = latest
        }
        onDispose { observation.close() }
    }

    val mediaDetectionLabel = when {
        !status.notificationListenerAccess -> "Notification Access not enabled"
        !status.mediaListenerConnected -> "Media listener disconnected"
        status.externalMediaSessions.isEmpty() -> "No external media sessions exposed"
        status.externalMediaSessions.size == 1 -> "1 external media session reported by Android"
        else -> status.externalMediaSessions.size.toString() +
            " external media sessions reported by Android"
    }

    val globalOutputLabel = when (status.globalOutputEqualizer.state) {
        LegacyGlobalEqualizerState.NOT_ATTEMPTED -> "Not attempted"
        LegacyGlobalEqualizerState.CONTROL_ACQUIRED ->
            "Control acquired · signal path not verified"
        LegacyGlobalEqualizerState.CONTROL_NOT_ACQUIRED -> "Control not acquired"
        LegacyGlobalEqualizerState.CONTROL_LOST -> "Control lost"
        LegacyGlobalEqualizerState.BYPASSED -> "Bypassed"
        LegacyGlobalEqualizerState.UNSUPPORTED -> "Unsupported by this audio stack"
        LegacyGlobalEqualizerState.ERROR -> "Error"
        LegacyGlobalEqualizerState.CLOSED -> "Released"
    }

    SonicGlassPanel(modifier = modifier.fillMaxWidth()) {
        SonicSectionCaption("EXTERNAL AUDIO COMPATIBILITY")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Media-session detection",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = mediaDetectionLabel,
                color = SonicColors.turquoise,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Experimental Global Output EQ",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = globalOutputLabel,
                color = SonicColors.turquoise,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "External DSP signal-path verification",
                color = SonicColors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Signal path · $signalPathLabel",
                color = SonicColors.turquoise,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = capability.userFacingSummary,
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                text = capability.sessionEventSummary,
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Text(
            text = "These are separate signals. A detected media session or acquired effect control does not prove that Spotify, YouTube, or other third-party audio is processed by Outer Sonic. Available output endpoints do not confirm the active playback route. Internal Player DSP is a separate path.",
            color = SonicColors.textSecondary,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
