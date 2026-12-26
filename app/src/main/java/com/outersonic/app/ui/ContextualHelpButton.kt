package com.outersonic.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outersonic.app.ui.theme.SonicColors

/**
 * Small, accessible "i" affordance for explaining a nearby control or status.
 * Help content is informational only and never changes audio settings.
 */
@Composable
fun ContextualHelpButton(
    title: String,
    message: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    var dialogVisible by rememberSaveable(title) { mutableStateOf(false) }

    IconButton(
        onClick = { dialogVisible = true },
        modifier = modifier
            .size(40.dp)
            .semantics { contentDescription = "What is this? $title" }
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(1.dp, SonicColors.turquoise, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "i",
                color = SonicColors.electricCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (dialogVisible) {
        AlertDialog(
            onDismissRequest = { dialogVisible = false },
            title = {
                Text(
                    title,
                    color = SonicColors.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    message,
                    color = SonicColors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { dialogVisible = false }) {
                    Text("Got it")
                }
            },
            containerColor = SonicColors.surfaceElevated,
            titleContentColor = SonicColors.textPrimary,
            textContentColor = SonicColors.textSecondary
        )
    }
}
