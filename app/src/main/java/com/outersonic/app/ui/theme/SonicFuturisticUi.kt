package com.outersonic.app.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/**
 * App-wide ambient HUD layer. It uses lightweight gradients and line work,
 * not a blurred room/background image, so the interface stays legible and
 * performant on a broad range of Android devices.
 */
@Composable
fun SonicFuturisticBackdrop(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "sonic-ambient")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambient-drift"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        SonicColors.backgroundTop,
                        SonicColors.background,
                        SonicColors.backgroundBottom
                    )
                )
            )
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cyanCenter = Offset(
                x = size.width * (0.88f - drift * 0.22f),
                y = size.height * (0.10f + drift * 0.18f)
            )
            val blueCenter = Offset(
                x = size.width * (0.04f + drift * 0.18f),
                y = size.height * 0.70f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SonicColors.electricCyan.copy(alpha = 0.15f), Color.Transparent),
                    center = cyanCenter,
                    radius = size.minDimension * 0.72f
                ),
                radius = size.minDimension * 0.72f,
                center = cyanCenter
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SonicColors.deepBlue.copy(alpha = 0.13f), Color.Transparent),
                    center = blueCenter,
                    radius = size.minDimension * 0.66f
                ),
                radius = size.minDimension * 0.66f,
                center = blueCenter
            )

            val gridStep = 44.dp.toPx()
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = SonicColors.electricCyan.copy(alpha = 0.035f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 0.7.dp.toPx()
                )
                x += gridStep
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(
                    color = SonicColors.electricCyan.copy(alpha = 0.028f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 0.7.dp.toPx()
                )
                y += gridStep
            }
            drawLine(
                color = SonicColors.electricCyan.copy(alpha = 0.055f),
                start = Offset(0f, size.height * (0.20f + drift * 0.16f)),
                end = Offset(size.width, size.height * (0.20f + drift * 0.16f)),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}

/**
 * Translucent, softly outlined panel used for primary control groups.
 * Transparency and a layered sheen provide a glass-like look without relying
 * on Android-version-specific backdrop blur APIs.
 */
@Composable
fun SonicGlassPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = SonicColors.glassSurface,
        contentColor = SonicColors.textPrimary,
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    SonicColors.glassBorder.copy(alpha = 0.95f),
                    SonicColors.electricCyan.copy(alpha = 0.28f),
                    SonicColors.deepBlue.copy(alpha = 0.34f)
                )
            )
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            SonicColors.glassHighlight.copy(alpha = 0.08f),
                            SonicColors.glassSurface.copy(alpha = 0.10f),
                            SonicColors.deepBlue.copy(alpha = 0.08f)
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun SonicAnimatedSpectrum(
    modifier: Modifier = Modifier,
    barCount: Int = 22,
    minHeight: Int = 5,
    maxHeight: Int = 30
) {
    val transition = rememberInfiniteTransition(label = "sonic-spectrum")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spectrum-phase"
    )

    Row(
        modifier = modifier.height((maxHeight + 4).dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        repeat(barCount.coerceIn(6, 36)) { index ->
            val wave = ((sin(phase + index * 0.58f) + 1f) / 2f)
            val envelope = 0.28f + 0.72f * wave
            val height = minHeight + ((maxHeight - minHeight) * envelope).toInt()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(SonicColors.ice, SonicColors.electricCyan, SonicColors.turquoise)
                        )
                    )
            )
        }
    }
}

@Composable
fun SonicPulseIndicator(
    modifier: Modifier = Modifier,
    active: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "sonic-status-pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse-alpha"
    )
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(
                if (active) SonicColors.electricCyan.copy(alpha = alpha)
                else SonicColors.textSecondary.copy(alpha = 0.55f)
            )
    )
}

@Composable
fun SonicSectionCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = SonicColors.electricCyan,
        fontSize = 9.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.65.sp
    )
}
