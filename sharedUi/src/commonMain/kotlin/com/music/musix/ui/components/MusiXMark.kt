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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.musix.data.settings.AppSettings
import kotlinx.coroutines.launch
import kotlin.math.PI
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

private const val BOB_SECONDS = 0.9f
private const val SHINE_SECONDS = 1.4f

/**
 * Brano's vinyl disc logo, doubling as Home's pull-to-refresh indicator and the cold-start splash mark.
 * Pulses gently with a sweeping sheen while refreshing and settles cleanly on release.
 * Static under Reduce animation.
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
    var bouncing by remember { mutableStateOf(false) }
    val releasedScale = remember { mutableFloatStateOf(1f) }
    val settle = remember { Animatable(1f) }
    val gleam = remember { Animatable(-1f) }

    LaunchedEffect(refreshing, reduced) {
        when {
            reduced -> { bouncing = false; settle.snapTo(1f) }
            refreshing -> {
                settle.snapTo(1f)
                bouncing = true
                val start = withFrameNanos { it }
                while (true) clock.floatValue = (withFrameNanos { it } - start) / 1_000_000_000f
            }
            bouncing -> {
                releasedScale.floatValue = pulse(clock.floatValue)
                bouncing = false
                settle.snapTo(0f)
                launch {
                    gleam.snapTo(0f)
                    gleam.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
                    gleam.snapTo(-1f)
                }
                settle.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f))
            }
        }
    }

    Canvas(modifier.height(height).aspectRatio(1f)) {
        val pull = if (reduced || bouncing) 0f else pullFraction().coerceIn(0f, 1f)
        val scaleFactor = when {
            reduced -> 1f
            bouncing -> pulse(clock.floatValue)
            settle.isRunning -> lerp(releasedScale.floatValue, 1f, settle.value)
            else -> lerp(0.88f, 1.06f, pull)
        }
        val sweep = when {
            reduced -> -1f
            gleam.value >= 0f -> gleam.value
            bouncing -> (clock.floatValue / SHINE_SECONDS) % 1f
            pull > 0f -> pull
            else -> -1f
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
        val dim = if (reduced && refreshing) 0.6f else 1f
        val fill: Brush = if (gradient != null) {
            Brush.linearGradient(
                gradient.map { it.copy(alpha = it.alpha * dim) },
                start = Offset(0f, VIEW_SIZE),
                end = Offset(VIEW_SIZE, 0f),
            )
        } else {
            SolidColor(color.copy(alpha = color.alpha * dim))
        }
        withTransform({
            scale(scaleFactor, scaleFactor, Offset(size.width / 2f, size.height / 2f))
            scale(size.width / VIEW_SIZE, size.height / VIEW_SIZE, Offset.Zero)
        }) {
            drawPath(OuterDisc, fill)
            drawPath(InnerRing, fill)
            if (shine != null) {
                drawPath(OuterDisc, shine)
                drawPath(InnerRing, shine)
            }
        }
    }
}

private fun pulse(seconds: Float): Float =
    1f + 0.08f * sin(2f * PI.toFloat() * seconds / BOB_SECONDS)
