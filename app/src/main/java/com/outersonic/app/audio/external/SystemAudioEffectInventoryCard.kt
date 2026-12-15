package com.outersonic.app.audio.external

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.outersonic.app.ui.theme.SonicColors

private const val MAX_VISIBLE_EFFECT_DESCRIPTORS = 6

private fun PlatformAudioEffectType.displayLabel(): String = when (this) {
    PlatformAudioEffectType.ACOUSTIC_ECHO_CANCELLER -> "Acoustic Echo Canceller"
    PlatformAudioEffectType.AUTOMATIC_GAIN_CONTROL -> "Automatic Gain Control"
    PlatformAudioEffectType.BASS_BOOST -> "Bass Boost"
    PlatformAudioEffectType.ENVIRONMENTAL_REVERB -> "Environmental Reverb"
    PlatformAudioEffectType.EQUALIZER -> "Equalizer"
    PlatformAudioEffectType.NOISE_SUPPRESSOR -> "Noise Suppressor"
    PlatformAudioEffectType.PRESET_REVERB -> "Preset Reverb"
    PlatformAudioEffectType.VIRTUALIZER -> "Virtualizer"
    PlatformAudioEffectType.DYNAMICS_PROCESSING -> "Dynamics Processing"
    PlatformAudioEffectType.LOUDNESS_ENHANCER -> "Loudness Enhancer"
    PlatformAudioEffectType.HAPTIC_GENERATOR -> "Haptic Generator"
    PlatformAudioEffectType.OTHER -> "Other Effect"
}

private fun PlatformAudioEffectConnectionMode.displayLabel(): String = when (this) {
    PlatformAudioEffectConnectionMode.INSERT -> "Insert"
    PlatformAudioEffectConnectionMode.AUXILIARY -> "Auxiliary"
    PlatformAudioEffectConnectionMode.POST_PROCESSING -> "Post Processing"
    PlatformAudioEffectConnectionMode.PRE_PROCESSING -> "Pre Processing"
    PlatformAudioEffectConnectionMode.UNKNOWN -> "Unknown connection"
}

/**
 * Reports Android's read-only effect inventory without implying that an external
 * application's session is reachable or that any third-party signal is processed.
 */
@Composable
fun SystemAudioEffectInventoryCard(
    inventory: SystemAudioEffectInventory?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status = when {
        isRefreshing -> "SCANNING"
        inventory == null -> "NOT CHECKED"
        inventory.state == SystemAudioEffectInventoryState.UNAVAILABLE -> "UNAVAILABLE"
        inventory.state == SystemAudioEffectInventoryState.EMPTY -> "NO EFFECTS REPORTED"
        inventory.hasInsertEqualizer -> "INSERT EQUALIZER ADVERTISED"
        else -> "NO INSERT EQUALIZER FOUND"
    }
    val detail = when {
        isRefreshing -> "Reading the effects advertised by Android."
        inventory == null -> "Refresh the inventory to inspect the platform's read-only effect descriptors."
        inventory.state == SystemAudioEffectInventoryState.UNAVAILABLE ->
            "Android did not provide an effect inventory for this query."
        inventory.state == SystemAudioEffectInventoryState.EMPTY ->
            "Android returned no platform audio-effect descriptors."
        inventory.hasInsertEqualizer ->
            "Android advertises an insert-mode Equalizer descriptor. This confirms descriptor availability only."
        else ->
            "Android reports ${inventory.descriptors.size} effect descriptor(s), but none is an insert-mode Equalizer."
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SonicColors.surface)
    ) {
        Column(
            modifier = Modifier.padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "SYSTEM AUDIO FX",
                color = SonicColors.electricCyan,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Platform effect inventory",
                    modifier = Modifier.weight(1f),
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = status,
                    color = SonicColors.turquoise,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = detail,
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            inventory?.takeIf {
                it.state == SystemAudioEffectInventoryState.AVAILABLE
            }?.let { snapshot ->
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        text = "${snapshot.descriptors.size} descriptor(s) reported by Android",
                        color = SonicColors.textSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        text = "REPORTED EFFECTS",
                        color = SonicColors.turquoise,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    snapshot.descriptors.take(MAX_VISIBLE_EFFECT_DESCRIPTORS)
                        .forEachIndexed { index, descriptor ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = descriptor.name.ifBlank { "Unnamed effect ${index + 1}" },
                                    color = SonicColors.textPrimary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val implementor = descriptor.implementor
                                    .takeIf(String::isNotBlank)
                                Text(
                                    text = buildString {
                                        append(descriptor.type.displayLabel())
                                        append(" · ")
                                        append(descriptor.connectionMode.displayLabel())
                                        implementor?.let {
                                            append(" · ")
                                            append(it)
                                        }
                                    },
                                    color = SonicColors.textSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    val remaining = snapshot.descriptors.size - MAX_VISIBLE_EFFECT_DESCRIPTORS
                    if (remaining > 0) {
                        Text(
                            text = "And $remaining more effect descriptor(s).",
                            color = SonicColors.textSecondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
            Text(
                text = "Read-only check: a descriptor does not prove that Outer Sonic can attach to another app's audio session or process Spotify, YouTube, or other third-party playback. Cross-app DSP is not active.",
                color = SonicColors.textSecondary,
                style = MaterialTheme.typography.labelSmall
            )
            Button(
                onClick = onRefresh,
                enabled = !isRefreshing,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SonicColors.electricCyan,
                    contentColor = SonicColors.background
                )
            ) {
                Text(
                    text = if (isRefreshing) "Scanning…" else "Refresh effect inventory",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
