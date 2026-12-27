package com.music.musix.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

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
private const val PROGRESS_JUMP_THRESHOLD = 0.03f
private const val PROGRESS_SWEEP_MS = 1250
private const val PROGRESS_TICK_MS = 220
private const val LOADING_BAR_FRACTION = 0.30f
private const val LOADING_BAR_SWEEP_MS = 1400
private val SMOOTH_SWEEP_EASING = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

// Fully opaque solid neutral colors — zero transparency or gradient shader overhead.
private val DECK_BG = Color(0xFF111111)
private val DECK_BORDER = Color(0xFF262628)
private val ART_BG = Color(0xFF1A1A1A)
private val ART_RIM = Color(0xFF2C2C2E)
private val TRACK_BG = Color(0xFF2A2A2C)
private val TRACK_FILL = Color(0xFFFFFFFF)
private val LOADING_BG = Color(0xFF1E1E20)
private val LOADING_BORDER = Color(0xFF3A3A3C)
private val LOADING_COUNTER_ARC = Color(0xFF5A5A5E)
private val SKIP_PRESSED_BG = Color(0xFF242426)
private val INK_PRIMARY = Color(0xFFF5F5F7)
private val INK_SECONDARY = Color(0xFF9A9AA0)
private val SKIP_INK_IDLE = Color(0xFFE0E0E2)

/**
 * Solid opaque monochromatic Miniplayer.
 *
 * Uses zero transparency, zero gradient shaders, pure Compose Canvas glyphs,
 * smooth animated progress fill (gliding from 0 on cold-start restore or seek),
 * refined loading animations during buffering/skipping, and fixed unscaled dock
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
    /** Live playback fraction (0f..1f), read strictly in draw/effect so ticks never recompose. */
    progress: (() -> Float)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val cardShape = remember { RoundedCornerShape(CARD_RADIUS) }
    val artShape = remember { RoundedCornerShape(ART_CORNER) }
    val swipe = rememberMiniPlayerSwipeState()

    val playLabel = stringResource(if (isPlaying) R.string.pause else R.string.play)
    val prevLabel = stringResource(R.string.widget_previous)
    val nextLabel = stringResource(R.string.widget_next)

    // Smoothly animates playback progress bar (handles cold-start restore jumps and seeks).
    val latestProgress by rememberUpdatedState(progress)
    val smoothProgress = remember { Animatable(0f) }

    LaunchedEffect(song.videoId) {
        smoothProgress.snapTo(0f)
    }

    LaunchedEffect(song.videoId, isLoading, isPlaying) {
        if (isLoading || latestProgress == null) return@LaunchedEffect
        snapshotFlow { (latestProgress?.invoke() ?: 0f).coerceIn(0f, 1f) }
            .distinctUntilChanged()
            .collectLatest { target ->
                val current = smoothProgress.value
                val delta = abs(target - current)
                if (delta < 0.0005f) return@collectLatest
                val duration = if (delta >= PROGRESS_JUMP_THRESHOLD) PROGRESS_SWEEP_MS else PROGRESS_TICK_MS
                val easing = if (delta >= PROGRESS_JUMP_THRESHOLD) SMOOTH_SWEEP_EASING else LinearEasing
                smoothProgress.animateTo(target, tween(durationMillis = duration, easing = easing))
            }
    }

    // Active only while buffering/skipping so idle/playing playback incurs zero animation overhead.
    val loadingBarPhase: (() -> Float)? = if (isLoading) {
        val transition = rememberInfiniteTransition(label = "miniLoadingBar")
        val phase by transition.animateFloat(
            initialValue = -LOADING_BAR_FRACTION,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = LOADING_BAR_SWEEP_MS, easing = SMOOTH_SWEEP_EASING),
                repeatMode = RepeatMode.Restart,
            ),
            label = "miniLoadingBarPhase",
        )
        val phaseGetter: () -> Float = { phase }
        phaseGetter
    } else {
        null
    }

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
            .background(DECK_BG)
            .border(1.dp, DECK_BORDER, cardShape)
            .drawWithContent {
                drawContent()
                // Solid opaque hairline progress / loading bar along bottom edge (draw-only).
                if (progress != null || isLoading) {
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
                        if (loadingBarPhase != null) {
                            val segW = trackWidth * LOADING_BAR_FRACTION
                            val startX = inset + loadingBarPhase() * trackWidth
                            clipRect(left = inset, top = y - 1f, right = inset + trackWidth, bottom = y + barH + 1f) {
                                drawRoundRect(
                                    color = TRACK_FILL,
                                    topLeft = Offset(startX, y),
                                    size = Size(segW, barH),
                                    cornerRadius = radius,
                                )
                            }
                        } else {
                            val fraction = smoothProgress.value.coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                drawRoundRect(
                                    color = TRACK_FILL,
                                    topLeft = Offset(inset, y),
                                    size = Size((trackWidth * fraction).coerceAtLeast(barH), barH),
                                    cornerRadius = radius,
                                )
                            }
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
            // Track identity region (clipped so swipes never overlap transport buttons).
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
                        .background(ART_BG)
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
                AnimatedContent(
                    targetState = song,
                    contentKey = { it.videoId },
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 5 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(120)) { -it / 5 })
                    },
                    modifier = Modifier.weight(1f),
                    label = "miniTrackInfo",
                ) { displayed ->
                    Column(Modifier.fillMaxWidth()) {
                        ExplicitSongTitle(
                            song = displayed,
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
                            text = displayed.artist,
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
            }
            Spacer(Modifier.width(10.dp))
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
    val bgColor by animateColorAsState(
        targetValue = if (pressed) SKIP_PRESSED_BG else DECK_BG,
        animationSpec = tween(90),
        label = "miniSkipBg",
    )
    val glyphColor = if (pressed) Color.White else SKIP_INK_IDLE
    Box(
        modifier = Modifier
            .size(SKIP_HIT_SIZE)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bgColor)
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
            val barW = w * 0.135f
            val barH = h * 0.72f
            val barTop = (h - barH) / 2f
            val cornerR = CornerRadius(barW / 2f)

            val triPath = Path()
            if (isNext) {
                val barX = w * 0.80f
                drawRoundRect(
                    color = glyphColor,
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
                val barX = w * 0.065f
                drawRoundRect(
                    color = glyphColor,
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
            drawPath(path = triPath, color = glyphColor)
            drawPath(
                path = triPath,
                color = glyphColor,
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
    AnimatedContent(
        targetState = isLoading,
        transitionSpec = {
            (fadeIn(tween(150)) + scaleIn(initialScale = 0.78f, animationSpec = tween(160))) togetherWith
                (fadeOut(tween(110)) + scaleOut(targetScale = 0.78f, animationSpec = tween(120)))
        },
        label = "miniPlayLoadMorph",
    ) { loading ->
        if (loading) {
            MiniOrbitalSpinner()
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
}

@Composable
private fun MiniOrbitalSpinner() {
    val transition = rememberInfiniteTransition(label = "miniOrbitalSpinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 920, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "miniSpinnerAngle",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "miniSpinnerBreathe",
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val mainStroke = remember(density) {
        Stroke(width = with(density) { 2.dp.toPx() }, cap = StrokeCap.Round)
    }
    val subStroke = remember(density) {
        Stroke(width = with(density) { 1.4.dp.toPx() }, cap = StrokeCap.Round)
    }
    Box(
        modifier = Modifier
            .size(PLAY_HIT_SIZE)
            .graphicsLayer {
                scaleX = breathe
                scaleY = breathe
            }
            .clip(CircleShape)
            .background(LOADING_BG)
            .border(0.8.dp, LOADING_BORDER, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(19.dp)) {
            rotate(angle) {
                drawArc(
                    color = LOADING_COUNTER_ARC,
                    startAngle = 180f,
                    sweepAngle = 60f,
                    useCenter = false,
                    style = subStroke,
                )
                drawArc(
                    color = Color.White,
                    startAngle = -60f,
                    sweepAngle = 115f,
                    useCenter = false,
                    style = mainStroke,
                )
            }
        }
    }
}
