/*
 * The colour background behind every page: ported from Melo's ambient background
 * (github.com/aarush-io/melo, GPL-3.0, AmbientBlobs.kt), with MusiX's own artwork palette.
 */
package com.music.musix.ui.theme

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.music.musix.data.settings.AppSettings
import com.music.musix.ui.player.artworkMeshColors
import com.music.musix.ui.graphics.forPixelAccess
import com.music.musix.ui.graphics.toImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** The playing song's artwork, set by whoever knows the player; read by the app's root to colour the background. */
object AmbientArtwork {
    val url = MutableStateFlow<String?>(null)
}

/** The colour background's drawing, provided by the app's root to the container every page is drawn in. */
val LocalAmbientBackground = androidx.compose.runtime.compositionLocalOf<(DrawScope.() -> Unit)?> { null }

/**
 * Draws [draw] (from [rememberAmbientBackground]) in a graphics layer of its own, under the
 * pages: its drift and colour fades redraw only that layer, never the pages above it or the
 * layer the glass records them into.
 */
@Composable
fun AmbientBackgroundLayer(draw: (DrawScope.() -> Unit)?, modifier: Modifier) {
    if (draw == null) return
    Spacer(modifier.graphicsLayer { }.drawBehind(draw))
}

/** Neutral monochrome studio tones when nothing is playing. */
fun ambientIdleColors(clearIcon: Boolean): List<Color> =
    if (clearIcon) listOf(Color(0xFF404040), Color(0xFF222222)) else listOf(Color(0xFF333333), Color(0xFF1A1A1A))

/**
 * Ultra-subtle monochromatic studio light wash over matte black: zero color
 * hues, zero image decode work, and zero idle CPU/GPU redraw loops.
 */
@Composable
fun rememberAmbientBackground(idle: List<Color>): (DrawScope.() -> Unit)? {
    val enabled by AppSettings.colorBackground.collectAsStateWithLifecycle()
    if (!enabled) return null
    val primary = Color(0xFFFFFFFF)
    val secondary = Color(0xFF8E8E93)
    return remember {
        {
            val w = size.width
            val h = size.height
            val primaryCenter = Offset(w * 0.18f, h * 0.04f)
            val primaryRadius = max(w, h) * 0.56f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = PRIMARY_ALPHA),
                        primary.copy(alpha = PRIMARY_ALPHA * 0.35f),
                        Color.Transparent,
                    ),
                    center = primaryCenter,
                    radius = primaryRadius,
                ),
                radius = primaryRadius,
                center = primaryCenter,
            )
            val secondaryCenter = Offset(w * 0.88f, h * 0.22f)
            val secondaryRadius = max(w, h) * 0.44f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondary.copy(alpha = SECONDARY_ALPHA),
                        secondary.copy(alpha = SECONDARY_ALPHA * 0.25f),
                        Color.Transparent,
                    ),
                    center = secondaryCenter,
                    radius = secondaryRadius,
                ),
                radius = secondaryRadius,
                center = secondaryCenter,
            )
        }
    }
}

private const val PRIMARY_ALPHA = 0.07f
private const val SECONDARY_ALPHA = 0.05f
