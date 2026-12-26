package com.outersonic.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.outersonic.app.R
import com.outersonic.app.audio.external.ExternalAudioStatusHub
import com.outersonic.app.audio.external.ExternalMediaDetectionState
import com.outersonic.app.audio.external.summarizeExternalMediaDetection
import com.outersonic.app.ui.theme.SonicColors
import com.outersonic.app.ui.theme.SonicGlassPanel
import com.outersonic.app.ui.theme.SonicSectionCaption

private const val MAX_VISIBLE_MEDIA_SESSIONS = 3

/**
 * Shows public media-session metadata independently from external DSP status.
 *
 * Notification Access is optional and user-enabled. This card never reads
 * notification text or track metadata and never treats a detected session
 * as proof that the third-party audio signal is processed by Outer Sonic.
 */
@Composable
fun ExternalMediaSessionStatusCard(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    var status by remember { mutableStateOf(ExternalAudioStatusHub.current) }
    var detailsExpanded by rememberSaveable(compact) { mutableStateOf(!compact) }

    DisposableEffect(Unit) {
        val observation = ExternalAudioStatusHub.observe { latest ->
            status = latest
        }
        onDispose { observation.close() }
    }

    val summary = summarizeExternalMediaDetection(status)
    val title = when (summary.state) {
        ExternalMediaDetectionState.ACCESS_REQUIRED ->
            stringResource(R.string.external_audio_media_access_required)
        ExternalMediaDetectionState.LISTENER_DISCONNECTED ->
            stringResource(R.string.external_audio_media_listener_disconnected)
        ExternalMediaDetectionState.SOURCE_AVAILABLE ->
            stringResource(R.string.external_audio_media_session_detected)
        ExternalMediaDetectionState.SOURCE_LABEL_UNAVAILABLE ->
            stringResource(R.string.external_audio_media_source_unavailable)
        ExternalMediaDetectionState.INTERNAL_PLAYER_ONLY ->
            stringResource(R.string.external_audio_internal_player_active)
        ExternalMediaDetectionState.NO_ACTIVE_MEDIA_SESSION ->
            stringResource(R.string.external_audio_no_active_media_session)
    }
    val needsSettings = summary.state == ExternalMediaDetectionState.ACCESS_REQUIRED ||
        summary.state == ExternalMediaDetectionState.LISTENER_DISCONNECTED
    val settingsLabel = if (summary.state == ExternalMediaDetectionState.ACCESS_REQUIRED) {
        stringResource(R.string.external_audio_enable_media_detection)
    } else {
        stringResource(R.string.external_audio_open_media_access_settings)
    }

    SonicGlassPanel(modifier = modifier.fillMaxWidth()) {
        SonicSectionCaption(stringResource(R.string.external_audio_media_session_heading))
        Text(
            text = title,
            color = SonicColors.textPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )

        val visibleSessions = status.externalMediaSessions.take(MAX_VISIBLE_MEDIA_SESSIONS)
        if (visibleSessions.size > 1) {
            visibleSessions.forEach { session ->
                Text(
                    text = stringResource(
                        R.string.external_audio_media_session_source,
                        session.appLabel.ifBlank {
                            stringResource(R.string.external_audio_media_session_unknown_app)
                        },
                        session.playbackState.displayLabel
                    ),
                    color = SonicColors.turquoise,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            val additionalCount = status.externalMediaSessions.size - visibleSessions.size
            if (additionalCount > 0) {
                Text(
                    text = stringResource(
                        R.string.external_audio_media_session_additional_count,
                        additionalCount
                    ),
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        } else if (summary.state == ExternalMediaDetectionState.SOURCE_AVAILABLE) {
            Text(
                text = stringResource(
                    R.string.external_audio_media_session_source,
                    summary.appLabel.orEmpty(),
                    summary.playbackState.displayLabel
                ),
                color = SonicColors.turquoise,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (compact && !detailsExpanded) {
            Text(
                text = "Detection reports app/playback metadata only · DSP path not verified.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
        if (!compact || detailsExpanded) {
            Text(
                text = stringResource(R.string.external_audio_media_session_scope),
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = stringResource(R.string.external_audio_media_session_disclaimer),
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
        if (compact) {
            OutlinedButton(
                onClick = { detailsExpanded = !detailsExpanded },
                modifier = Modifier.fillMaxWidth().testTag("outer_sonic_media_session_details_toggle")
            ) {
                Text(if (detailsExpanded) "Less details" else "More details")
            }
        }

        if (needsSettings) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SonicColors.electricCyan,
                        contentColor = SonicColors.background
                    )
                ) {
                    Text(settingsLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
