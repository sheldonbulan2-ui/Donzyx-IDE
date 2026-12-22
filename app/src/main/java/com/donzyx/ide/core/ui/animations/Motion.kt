package com.donzyx.ide.core.ui.animations

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import kotlin.math.PI
import kotlin.math.sin

object MotionDurations {
    const val FAST = 150
    const val NORMAL = 240
    const val EMPHASIZED = 300
}

@Composable
fun shimmerBrush(): Brush {
    val c = DonzyxThemeTokens.colors
    if (DonzyxThemeTokens.reduceMotion) {
        return Brush.linearGradient(listOf(c.surfaceElevated, c.surfaceElevated))
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    return Brush.linearGradient(
        colors = listOf(c.surfaceElevated, c.border.copy(alpha = 0.65f), c.surfaceElevated),
        start = Offset(x - 400f, 0f),
        end = Offset(x, 0f)
    )
}

@Composable
fun PulsingStatusDot(
    color: Color,
    size: Dp = 8.dp,
    active: Boolean = true
) {
    val reduced = DonzyxThemeTokens.reduceMotion
    val alpha = if (active && !reduced) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val a by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        )
        a
    } else 1f

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}

@Composable
fun VoiceWaveformCanvas(
    modifier: Modifier = Modifier,
    isActive: Boolean = true
) {
    val c = DonzyxThemeTokens.colors
    val reduced = DonzyxThemeTokens.reduceMotion
    val phase = if (isActive && !reduced) {
        val transition = rememberInfiniteTransition(label = "wave")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        p
    } else 0f

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val layers = listOf(
            Triple(c.accent, 0.38f, 1.0f),
            Triple(Color(0xFF06B6D4), 0.28f, 1.7f),
            Triple(Color(0xFF818CF8), 0.22f, 2.3f)
        )
        layers.forEachIndexed { idx, (color, ampFactor, freq) ->
            val path = Path()
            val amp = if (isActive) cy * ampFactor else cy * 0.05f
            val steps = 80
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = t * w
                val envelope = sin(t * PI).toFloat()
                val y = cy + sin(t * freq * 2f * PI + phase + idx * 1.1f).toFloat() * amp * envelope
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = color.copy(alpha = if (idx == 0) 0.9f else 0.55f),
                style = Stroke(width = if (idx == 0) 4.dp.toPx() else 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
