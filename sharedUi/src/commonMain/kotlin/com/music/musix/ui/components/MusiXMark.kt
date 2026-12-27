package com.music.musix.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.musix.data.settings.AppSettings
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

// BRANO vinyl disc mark in a normalized 100x100 viewport (outer disc + inner groove ring + spindle hole).
private const val VIEW_SIZE = 100f
private val OuterDisc = Path().apply {
    fillType = PathFillType.EvenOdd
    addOval(Rect(4f, 4f, 96f, 96f))
    addOval(Rect(28.5f, 28.5f, 71.5f, 71.5f))
}
private val InnerRing = Path().apply {
    fillType = PathFillType.EvenOdd
    addOval(Rect(32f, 32f, 68f, 68f))
    addOval(Rect(40.5f, 40.5f, 59.5f, 59.5f))
}

private val OuterArcStroke = Stroke(width = 4.5f, cap = StrokeCap.Round)
private val InnerArcStroke = Stroke(width = 2.8f, cap = StrokeCap.Round)
private const val SPIN_DEG_PER_SEC = 330f
private const val RAMP_SECONDS = 0.28f
private const val PULSE_SECONDS = 1.15f
private const val SHINE_SECONDS = 1.3f

/**
 * Brano's vinyl disc logo, doubling as Home's top-right pull-to-refresh indicator and the
 * cold-start splash mark. Rotates smoothly like a turntable vinyl with visible specular groove
 * arcs while pulling/refreshing, then coasts gently to rest with a gleam. Static under Reduce animation.
 */
@Composable
fun MusiXMark(
    refreshing: Boolean,
    pullFraction: () -> Float,
    height: Dp,
    color: Color,
    shineColor: Color,
    modifier: Modifier = Modifier,
    /** Draws the logo in the app icon's crimson gradient (bottom-left to top-right) instead of [color]. */
    gradient: List<Color>? = null,
) {
    val reduced by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val clock = remember { mutableFloatStateOf(0f) }
    val spinAngle = remember { mutableFloatStateOf(0f) }
    var spinning by remember { mutableStateOf(false) }
    val releasedScale = remember { mutableFloatStateOf(1f) }
    val settle = remember { Animatable(1f) }
    val coast = remember { Animatable(0f) }
    val gleam = remember { Animatable(-1f) }
    val dim = if (reduced && refreshing) 0.6f else 1f
    val fillBrush: Brush = remember(color, gradient, dim) {
        if (gradient != null) {
            Brush.linearGradient(
                gradient.map { it.copy(alpha = it.alpha * dim) },
                start = Offset(0f, VIEW_SIZE),
                end = Offset(VIEW_SIZE, 0f),
            )
        } else {
            SolidColor(color.copy(alpha = color.alpha * dim))
        }
    }

    LaunchedEffect(refreshing, reduced) {
        when {
            reduced -> {
                spinning = false
                settle.snapTo(1f)
                coast.snapTo(0f)
            }
            refreshing -> {
                settle.snapTo(1f)
                coast.snapTo(0f)
                spinning = true
                var lastNanos = withFrameNanos { it }
                val startNanos = lastNanos
                while (true) {
                    val now = withFrameNanos { it }
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    lastNanos = now
                    val elapsed = (now - startNanos) / 1_000_000_000f
                    clock.floatValue = elapsed
                    // Smooth ease-in to turntable speed so starting never snaps.
                    val speedFactor = min(1f, elapsed / RAMP_SECONDS).let { it * (2f - it) }
                    spinAngle.floatValue = (spinAngle.floatValue + SPIN_DEG_PER_SEC * speedFactor * dt) % 360f
                }
            }
            spinning -> {
                releasedScale.floatValue = pulse(clock.floatValue)
                val startAngle = spinAngle.floatValue
                // Coast gently forward to the next clean 360° upright stop.
                val remain = ((360f - (startAngle % 360f)) % 360f).let { if (it < 45f) it + 360f else it }
                spinning = false
                settle.snapTo(0f)
                coast.snapTo(0f)
                launch {
                    gleam.snapTo(0f)
                    gleam.animateTo(1f, tween(820, easing = FastOutSlowInEasing))
                    gleam.snapTo(-1f)
                }
                launch {
                    coast.animateTo(remain, spring(dampingRatio = 0.72f, stiffness = 95f)) {
                        spinAngle.floatValue = (startAngle + value) % 360f
                    }
                }
                settle.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 220f))
            }
        }
    }

    Canvas(modifier.height(height).aspectRatio(1f)) {
        val pull = if (reduced || spinning) 0f else pullFraction().coerceIn(0f, 1f)
        val scaleFactor = when {
            reduced -> 1f
            spinning -> pulse(clock.floatValue)
            settle.isRunning -> lerp(releasedScale.floatValue, 1f, settle.value)
            pull > 0f -> lerp(0.86f, 1.05f, pull)
            else -> 1f
        }
        val angle = when {
            reduced -> 0f
            spinning || coast.isRunning -> spinAngle.floatValue
            pull > 0f -> pull * 210f
            else -> 0f
        }
        val sweep = when {
            reduced -> -1f
            gleam.value >= 0f -> gleam.value
            spinning -> (clock.floatValue / SHINE_SECONDS) % 1f
            pull > 0f -> pull
            else -> -1f
        }
        val grooveAlpha = when {
            reduced -> 0f
            spinning -> 0.55f * min(1f, clock.floatValue / RAMP_SECONDS)
            pull > 0f -> 0.45f * pull
            settle.isRunning -> 0.45f * (1f - settle.value)
            else -> 0f
        }
        val shine = if (sweep in 0f..1f) {
            val x = lerp(-45f, 145f, sweep)
            Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to shineColor,
                1f to Color.Transparent,
                start = Offset(x - 25f, VIEW_SIZE),
                end = Offset(x + 25f, 0f),
            )
        } else null
        val pivot = Offset(size.width / 2f, size.height / 2f)
        withTransform({
            scale(scaleFactor, scaleFactor, pivot)
            scale(size.width / VIEW_SIZE, size.height / VIEW_SIZE, Offset.Zero)
        }) {
            rotate(angle, Offset(50f, 50f)) {
                drawPath(OuterDisc, fillBrush)
                drawPath(InnerRing, fillBrush)
                // Twin rotating specular arcs make the turntable spin visibly crisp even on a solid disc.
                if (grooveAlpha > 0f) {
                    val arcColor = Color.Black.copy(alpha = grooveAlpha * 0.42f)
                    val hiColor = Color.White.copy(alpha = grooveAlpha * 0.55f)
                    drawArc(
                        color = arcColor,
                        startAngle = -35f,
                        sweepAngle = 70f,
                        useCenter = false,
                        topLeft = Offset(16f, 16f),
                        size = Size(68f, 68f),
                        style = OuterArcStroke,
                    )
                    drawArc(
                        color = arcColor,
                        startAngle = 145f,
                        sweepAngle = 70f,
                        useCenter = false,
                        topLeft = Offset(16f, 16f),
                        size = Size(68f, 68f),
                        style = OuterArcStroke,
                    )
                    drawArc(
                        color = hiColor,
                        startAngle = 55f,
                        sweepAngle = 45f,
                        useCenter = false,
                        topLeft = Offset(20f, 20f),
                        size = Size(60f, 60f),
                        style = InnerArcStroke,
                    )
                    drawArc(
                        color = hiColor,
                        startAngle = 235f,
                        sweepAngle = 45f,
                        useCenter = false,
                        topLeft = Offset(20f, 20f),
                        size = Size(60f, 60f),
                        style = InnerArcStroke,
                    )
                }
            }
            if (shine != null) {
                drawPath(OuterDisc, shine)
                drawPath(InnerRing, shine)
            }
        }
    }
}

private fun pulse(seconds: Float): Float =
    1f + 0.045f * sin(2f * PI.toFloat() * seconds / PULSE_SECONDS) * min(1f, seconds / RAMP_SECONDS)
