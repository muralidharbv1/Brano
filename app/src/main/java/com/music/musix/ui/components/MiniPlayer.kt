package com.music.musix.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.musix.R
import com.music.musix.data.model.ROW_ART_PX
import com.music.musix.data.model.Song
import com.music.musix.data.model.artworkAt
import com.music.musix.ui.haptics.Haptic
import com.music.musix.ui.haptics.rememberHaptics
import com.music.musix.ui.player.LocalMiniAutoMixArtwork
import com.music.musix.ui.player.PlayerDock

private val CARD_RADIUS = 26.dp
private val ART_SIZE = 48.dp
private val ART_CORNER = 14.dp
private val ROW_PAD_START = 12.dp
private val ROW_PAD_END = 10.dp
private val ROW_PAD_VERTICAL = 11.dp

private val SKIP_HIT_SIZE = 38.dp
private val PLAY_HIT_SIZE = 42.dp
private val TRANSPORT_GAP = 4.dp

private val PROGRESS_INSET = 22.dp
private val PROGRESS_HEIGHT = 2.dp

private val DECK_TOP = Color(0xFF161616)
private val DECK_BOTTOM = Color(0xFF090909)
private val BORDER_TOP = Color.White.copy(alpha = 0.20f)
private val BORDER_BOTTOM = Color.White.copy(alpha = 0.08f)
private val ART_RIM = Color.White.copy(alpha = 0.14f)
private val TRACK_BG = Color.White.copy(alpha = 0.12f)
private val TRACK_FILL_START = Color.White.copy(alpha = 0.68f)
private val TRACK_FILL_END = Color.White.copy(alpha = 0.96f)
private val INK_PRIMARY = Color(0xFFF5F5F7)
private val INK_SECONDARY = Color(0xFF9A9AA0)

/**
 * Redesigned luxury minimalist monochromatic Miniplayer.
 *
 * Uses pure Compose Canvas glyphs tailored specifically for this compact deck,
 * zero-recomposition draw-phase progress rendering, and fixed unscaled dock
 * bounds so the Main Player's artwork lands pixel-perfectly on collapse.
 */
@Composable
fun MiniPlayer(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    /** Where the player's artwork lands when it closes into this bar. */
    dock: PlayerDock? = null,
    /** Dragging the bar up into the player. */
    pull: MiniPlayerPull? = null,
    /** Live playback fraction (0f..1f), read strictly in draw so ticks never recompose. */
    progress: (() -> Float)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val cardShape = remember { RoundedCornerShape(CARD_RADIUS) }
    val artShape = remember { RoundedCornerShape(ART_CORNER) }
    val swipe = rememberMiniPlayerSwipeState()

    val deckBrush = remember {
        Brush.verticalGradient(listOf(DECK_TOP, DECK_BOTTOM))
    }
    val borderBrush = remember {
        Brush.verticalGradient(listOf(BORDER_TOP, BORDER_BOTTOM))
    }
    val fillBrush = remember {
        Brush.horizontalGradient(listOf(TRACK_FILL_START, TRACK_FILL_END))
    }
    val playLabel = stringResource(if (isPlaying) R.string.pause else R.string.play)
    val prevLabel = stringResource(R.string.widget_previous)
    val nextLabel = stringResource(R.string.widget_next)

    Box(
        modifier = modifier
            .padding(horizontal = BAR_GUTTER)
            .miniPlayerGestures(
                pull = pull,
                swipe = swipe,
                onNext = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                onPrevious = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
            )
            .clip(cardShape)
            .background(deckBrush)
            .border(1.dp, borderBrush, cardShape)
            .drawWithContent {
                drawContent()
                // Subtle top interior sheen catching light like machined glass.
                val sheenInset = 26.dp.toPx()
                if (size.width > sheenInset * 2f) {
                    val y = 1.dp.toPx()
                    drawLine(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.14f),
                            1f to Color.Transparent,
                            startX = sheenInset,
                            endX = size.width - sheenInset,
                        ),
                        start = Offset(sheenInset, y),
                        end = Offset(size.width - sheenInset, y),
                        strokeWidth = 0.8.dp.toPx(),
                    )
                }
                // Refined hairline playback progress bar along bottom edge (draw-only).
                if (progress != null) {
                    val inset = PROGRESS_INSET.toPx()
                    val trackWidth = (size.width - inset * 2f).coerceAtLeast(0f)
                    if (trackWidth > 0f) {
                        val barH = PROGRESS_HEIGHT.toPx()
                        val y = size.height - barH - 2.5.dp.toPx()
                        val radius = CornerRadius(barH / 2f)
                        drawRoundRect(
                            color = TRACK_BG,
                            topLeft = Offset(inset, y),
                            size = Size(trackWidth, barH),
                            cornerRadius = radius,
                        )
                        val fraction = progress().coerceIn(0f, 1f)
                        if (fraction > 0f) {
                            drawRoundRect(
                                brush = fillBrush,
                                topLeft = Offset(inset, y),
                                size = Size((trackWidth * fraction).coerceAtLeast(barH), barH),
                                cornerRadius = radius,
                            )
                        }
                    }
                }
            }
            .clickable(onClick = onExpand),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = ROW_PAD_START,
                    end = ROW_PAD_END,
                    top = ROW_PAD_VERTICAL,
                    bottom = ROW_PAD_VERTICAL,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Track identity region (slides cleanly under horizontal skip swipes).
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clipToBounds()
                    .miniPlayerSwipeContent(swipe),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(ART_SIZE)
                        .playerDockArt(dock, ART_CORNER)
                        .clip(artShape)
                        .background(Color(0xFF1A1A1A))
                        .border(0.6.dp, ART_RIM, artShape),
                ) {
                    val miniArtModel = song.thumbnailUrl?.artworkAt(ROW_ART_PX)
                    val autoMixArtwork = LocalMiniAutoMixArtwork.current
                    if (autoMixArtwork != null) {
                        autoMixArtwork(miniArtModel, Modifier.fillMaxSize())
                    } else {
                        Crossfade(
                            targetState = miniArtModel,
                            animationSpec = tween(200),
                            label = "miniArtCrossfade",
                        ) { model ->
                            AsyncImage(
                                model = model,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    ExplicitSongTitle(
                        song = song,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.5.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.W600,
                            letterSpacing = (-0.15).sp,
                        ),
                        color = INK_PRIMARY,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.W400,
                            letterSpacing = 0.05.sp,
                        ),
                        color = INK_SECONDARY,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            // Bespoke compact transport deck: non-overlapping targets + instant spring press feel.
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniSkipButton(
                    isNext = false,
                    contentDescription = prevLabel,
                    onClick = {
                        haptics.play(Haptic.SkipPrevious)
                        onPrevious()
                    },
                )
                Spacer(Modifier.width(TRANSPORT_GAP))
                MiniPlayPauseButton(
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    contentDescription = playLabel,
                    onClick = {
                        haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                        onPlayPause()
                    },
                )
                Spacer(Modifier.width(TRANSPORT_GAP))
                MiniSkipButton(
                    isNext = true,
                    contentDescription = nextLabel,
                    onClick = {
                        haptics.play(Haptic.SkipNext)
                        onNext()
                    },
                )
            }
        }
    }
}

@Composable
private fun MiniSkipButton(
    isNext: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "miniSkipScale",
    )
    val bgAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.12f else 0f,
        animationSpec = tween(100),
        label = "miniSkipBg",
    )
    Box(
        modifier = Modifier
            .size(SKIP_HIT_SIZE)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = bgAlpha))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val w = size.width
            val h = size.height
            val color = INK_PRIMARY.copy(alpha = if (pressed) 1f else 0.88f)
            val barW = w * 0.135f
            val barH = h * 0.72f
            val barTop = (h - barH) / 2f
            val cornerR = CornerRadius(barW / 2f)

            val triPath = Path()
            if (isNext) {
                // Sleek forward triangle pointing toward trailing vertical bar.
                val barX = w * 0.80f
                drawRoundRect(
                    color = color,
                    topLeft = Offset(barX, barTop),
                    size = Size(barW, barH),
                    cornerRadius = cornerR,
                )
                val x0 = w * 0.14f
                val x1 = w * 0.72f
                triPath.moveTo(x0, barTop + h * 0.04f)
                triPath.lineTo(x1, h * 0.5f)
                triPath.lineTo(x0, barTop + barH - h * 0.04f)
                triPath.close()
            } else {
                // Sleek mirrored backward triangle pointing toward leading vertical bar.
                val barX = w * 0.065f
                drawRoundRect(
                    color = color,
                    topLeft = Offset(barX, barTop),
                    size = Size(barW, barH),
                    cornerRadius = cornerR,
                )
                val x0 = w * 0.86f
                val x1 = w * 0.28f
                triPath.moveTo(x0, barTop + h * 0.04f)
                triPath.lineTo(x1, h * 0.5f)
                triPath.lineTo(x0, barTop + barH - h * 0.04f)
                triPath.close()
            }
            drawPath(path = triPath, color = color)
            drawPath(
                path = triPath,
                color = color,
                style = Stroke(width = w * 0.07f, join = StrokeJoin.Round, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun MiniPlayPauseButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "miniPlayScale",
    )
    if (isLoading) {
        Box(
            modifier = Modifier
                .size(PLAY_HIT_SIZE)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.11f))
                .border(0.8.dp, Color.White.copy(alpha = 0.20f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(19.dp),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(PLAY_HIT_SIZE)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(Color.White)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (fadeIn(tween(130)) + scaleIn(initialScale = 0.72f, animationSpec = tween(130))) togetherWith
                        (fadeOut(tween(100)) + scaleOut(targetScale = 0.72f, animationSpec = tween(100)))
                },
                label = "miniPlayPauseGlyph",
            ) { playing ->
                Canvas(modifier = Modifier.size(16.dp)) {
                    val w = size.width
                    val h = size.height
                    if (playing) {
                        // Crisp rounded capsule pause bars.
                        val barW = w * 0.22f
                        val barH = h * 0.78f
                        val top = (h - barH) / 2f
                        val gap = w * 0.24f
                        val left = (w - (barW * 2f + gap)) / 2f
                        val r = CornerRadius(barW / 2f)
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = Offset(left, top),
                            size = Size(barW, barH),
                            cornerRadius = r,
                        )
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = Offset(left + barW + gap, top),
                            size = Size(barW, barH),
                            cornerRadius = r,
                        )
                    } else {
                        // Optically centered solid rounded-vertex play triangle.
                        val path = Path().apply {
                            val left = w * 0.24f
                            val right = w * 0.86f
                            val top = h * 0.14f
                            val bottom = h * 0.86f
                            moveTo(left, top)
                            lineTo(right, h * 0.5f)
                            lineTo(left, bottom)
                            close()
                        }
                        drawPath(path = path, color = Color.Black)
                        drawPath(
                            path = path,
                            color = Color.Black,
                            style = Stroke(width = w * 0.09f, join = StrokeJoin.Round, cap = StrokeCap.Round),
                        )
                    }
                }
            }
        }
    }
}
