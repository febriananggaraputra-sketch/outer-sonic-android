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
            }?.let {
                Text(
                    text = "${it.descriptors.size} descriptor(s) reported by Android",
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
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
