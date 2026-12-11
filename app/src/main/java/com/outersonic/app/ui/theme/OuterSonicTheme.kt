package com.outersonic.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val OuterSonicDarkColorScheme = darkColorScheme(
    primary = SonicColors.electricCyan,
    onPrimary = SonicColors.background,
    secondary = SonicColors.turquoise,
    onSecondary = SonicColors.background,
    background = SonicColors.background,
    onBackground = SonicColors.textPrimary,
    surface = SonicColors.surface,
    onSurface = SonicColors.textPrimary,
    surfaceVariant = SonicColors.surfaceElevated,
    onSurfaceVariant = SonicColors.textSecondary,
    outline = SonicColors.border
)

@Composable
fun OuterSonicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OuterSonicDarkColorScheme,
        content = content
    )
}
