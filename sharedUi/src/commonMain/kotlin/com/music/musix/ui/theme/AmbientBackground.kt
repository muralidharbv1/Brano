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

/** Idle backdrop tones tuned for Obsidian Studio when nothing is playing. */
fun ambientIdleColors(clearIcon: Boolean): List<Color> =
    if (clearIcon) listOf(Color(0xFF3E4C6B), Color(0xFF232C40)) else listOf(Color(0xFF2B3A67), Color(0xFF6E5327))

/**
 * Lightweight studio aura drawn behind every page: two subtle radial washes
 * tinted from the playing track's artwork that crossfade only when the track
 * changes, resting at zero idle CPU/GPU cost between tracks.
 */
@Composable
fun rememberAmbientBackground(idle: List<Color>): (DrawScope.() -> Unit)? {
    val enabled by AppSettings.colorBackground.collectAsStateWithLifecycle()
    val reduced by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val artwork by AmbientArtwork.url.collectAsStateWithLifecycle()
    val context = LocalPlatformContext.current

    var songColors by remember { mutableStateOf<List<Color>?>(null) }
    LaunchedEffect(artwork, enabled) {
        if (!enabled) return@LaunchedEffect
        val url = artwork ?: run { songColors = null; return@LaunchedEffect }
        val request = ImageRequest.Builder(context).data(url).size(128).forPixelAccess().build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toImageBitmap()
            ?: return@LaunchedEffect
        songColors = withContext(Dispatchers.Default) { artworkMeshColors(bitmap) }
    }
    val spec = if (reduced) snap<Color>() else tween(COLOR_FADE_MS)
    val main by animateColorAsState(ambientTone(songColors?.getOrNull(0) ?: idle[0]), spec, label = "ambientMain")
    val second by animateColorAsState(
        ambientTone(songColors?.getOrNull(1) ?: idle.getOrNull(1) ?: companion(idle[0])),
        spec,
        label = "ambientSecond",
    )

    if (!enabled) return null
    return remember(main, second) {
        {
            val w = size.width
            val h = size.height
            val primaryCenter = Offset(w * 0.16f, h * 0.08f)
            val primaryRadius = max(w, h) * 0.56f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        main.copy(alpha = ALPHA),
                        main.copy(alpha = ALPHA * 0.36f),
                        Color.Transparent,
                    ),
                    center = primaryCenter,
                    radius = primaryRadius,
                ),
                radius = primaryRadius,
                center = primaryCenter,
            )
            val secondaryCenter = Offset(w * 0.90f, h * 0.24f)
            val secondaryRadius = max(w, h) * 0.44f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        second.copy(alpha = ALPHA * 0.72f),
                        second.copy(alpha = ALPHA * 0.22f),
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

/** Keeps the wash restrained so obsidian contrast stays crisp. */
private fun ambientTone(color: Color): Color {
    val (h, s, v) = color.toHsv()
    return Color.hsv(h, (s * 0.85f).coerceIn(0f, 1f), v.coerceIn(0.45f, 0.78f), color.alpha)
}

/** A second colour beside [color]: 28° on round the wheel, a little darker. */
private fun companion(color: Color): Color {
    val (h, s, v) = color.toHsv()
    return Color.hsv((h + 28f) % 360f, s, v * 0.78f)
}

private fun Color.toHsv(): Triple<Float, Float, Float> {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val d = max - min
    val h = when {
        d == 0f -> 0f
        max == red -> 60f * (((green - blue) / d) % 6f)
        max == green -> 60f * ((blue - red) / d + 2f)
        else -> 60f * ((red - green) / d + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return Triple(h, if (max == 0f) 0f else d / max, max)
}

private const val ALPHA = 0.26f
private const val COLOR_FADE_MS = 800
