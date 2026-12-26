package com.music.musix.ui.components

import com.music.musix.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.musix.data.model.ROW_ART_PX
import com.music.musix.data.model.Song
import com.music.musix.data.model.artworkAt
import com.music.musix.data.settings.AppSettings
import com.music.musix.sharedui.resources.Res as SharedRes
import com.music.musix.sharedui.resources.ic_player_next
import com.music.musix.ui.components.thumbnailBorder
import com.music.musix.ui.haptics.Haptic
import com.music.musix.ui.haptics.rememberHaptics
import com.music.musix.ui.player.PlayerDock
import com.music.musix.ui.player.LocalMiniAutoMixArtwork
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateDpAsState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The transport buttons' touch target. Material's default 48dp is what a bar
 * this slim is really made of, so it sets the height on its own.
 */
private val GLYPH_SLOT = 44.dp

/**
 * The play and skip glyphs themselves.
 *
 * Deliberately grown inside [GLYPH_SLOT] rather than by growing the slot: the
 * slot is level with the 40dp artwork opposite it, and it is the taller of the
 * two that sets the row's height — so a bigger slot would make the whole bar
 * taller, which is not what a bigger glyph is being asked for. At 36 there is
 * still 4dp of clearance to the slot's edge on every side.
 */
private val GLYPH_SIZE = 36.dp

/** The spinner that stands in for the play glyph, kept in proportion to it. */
private val SPINNER_SIZE = 25.dp

/**
 * The gap between the two transport controls.
 *
 * Material asks for at least 8dp between adjacent touch targets, and these had
 * none: two [GLYPH_SLOT] boxes sharing an edge, so the boundary between "pause"
 * and "skip" was a line with nothing either side of it. What space there looked
 * to be was only the margin each glyph keeps inside its own slot, and a thumb
 * lands on a target's edge far more often than it lands on a glyph's.
 *
 * Taken from the title's width rather than the bar's height, so nothing above
 * or below it moves.
 */
private val TRANSPORT_GAP = 8.dp

/**
 * Vertical padding, which with the [ART_SIZE] artwork sets the bar's height at
 * 66dp and so its pill radius at 33.
 */
private val ROW_PADDING_VERTICAL = 10.dp

/**
 * Horizontal padding, deliberately larger than the vertical.
 *
 * A pill's ends are semicircles, so the edge nearest the artwork is not the
 * one beside it but the one curving away above and below it. At the artwork's
 * top corner that edge has already come 8.4dp in from the left — level with
 * where square corners would have put the whole side. Padding the ends by the
 * vertical figure would leave the artwork touching the curve; 14 clears it
 * with room, and reads as centred rather than jammed into the round.
 */
private val ROW_PADDING_HORIZONTAL = 14.dp

/**
 * The artwork's corner, on the 8dp every other thumbnail in the app carries.
 *
 * It used to be 7, picked so the bar's corner could sit concentric with it.
 * A pill has no corner to be concentric with — its radius is whatever half the
 * height happens to be — so that constraint is gone and the artwork can go
 * back to matching [SongRow].
 */
private val ART_CORNER = 13.dp

/**
 * The cover's side, and so with [ROW_PADDING_VERTICAL] the bar's height. It was
 * 40; the bar reads better a size up, and the transport grew by the same step
 * so the two ends of the row still weigh the same.
 */
private val ART_SIZE = 46.dp

/** The mini player's cover for a music video: 16:9 at the cover's own height. */
private val VIDEO_ART_WIDTH = 82.dp

/** Inset so the hairline progress bar clears the floating bar's 24.dp curved ends. */
private val PROGRESS_INSET = 18.dp
private val PROGRESS_HEIGHT = 2.dp

/** Frosted mini player that rides just above the floating tab bar. */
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
    val shape = remember { RoundedCornerShape(24.dp) }
    val swipe = rememberMiniPlayerSwipeState()
    val deckTop = MaterialTheme.colorScheme.surfaceVariant
    val deckBottom = MaterialTheme.colorScheme.surface
    val deckBrush = remember(deckTop, deckBottom) {
        Brush.verticalGradient(listOf(deckTop, deckBottom))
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
            .clip(shape)
            .background(deckBrush)
            .border(0.8.dp, Color.White.copy(alpha = 0.13f), shape)
            .drawWithContent {
                drawContent()
                // Subtle top specular hairline for frosted anodized-glass depth.
                val sheenInset = 22.dp.toPx()
                if (size.width > sheenInset * 2f) {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.12f),
                            1f to Color.Transparent,
                            startX = sheenInset,
                            endX = size.width - sheenInset,
                        ),
                        start = Offset(sheenInset, 0.8.dp.toPx()),
                        end = Offset(size.width - sheenInset, 0.8.dp.toPx()),
                        strokeWidth = 0.8.dp.toPx(),
                    )
                }
                // Minimal hairline playback progress bar along the bottom edge.
                if (progress != null) {
                    val inset = PROGRESS_INSET.toPx()
                    val trackWidth = (size.width - inset * 2f).coerceAtLeast(0f)
                    if (trackWidth > 0f) {
                        val barH = PROGRESS_HEIGHT.toPx()
                        val y = size.height - barH - 2.dp.toPx()
                        val radius = CornerRadius(barH / 2f)
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.14f),
                            topLeft = Offset(inset, y),
                            size = Size(trackWidth, barH),
                            cornerRadius = radius,
                        )
                        val fraction = progress().coerceIn(0f, 1f)
                        if (fraction > 0f) {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.90f),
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
                    horizontal = ROW_PADDING_HORIZONTAL,
                    vertical = ROW_PADDING_VERTICAL,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A music video plays here at its own 16:9, as the web player's
            // mini player does, rather than cropped into the square cover —
            // only while it plays here (Settings). Otherwise the cover stays
            // the square every other track has.
            val showsVideo = false
            val artWidth by animateDpAsState(
                targetValue = if (showsVideo) VIDEO_ART_WIDTH else ART_SIZE,
                label = "miniArtWidth",
            )
            // The swiping half of the bar: cover, title, artist, in one row that
            // slides and fades together, so the two halves of a track change as
            // one piece.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .miniPlayerSwipeContent(swipe),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = artWidth, height = ART_SIZE)
                        .playerDockArt(dock, ART_CORNER)
                        .clip(RoundedCornerShape(ART_CORNER))
                        .thumbnailBorder(RoundedCornerShape(ART_CORNER))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    val miniArtModel = song.thumbnailUrl?.artworkAt(ROW_ART_PX)
                    // AutoMix's artwork transition, provided by the host that knows the queue.
                    val autoMixArtwork = LocalMiniAutoMixArtwork.current
                    if (autoMixArtwork != null) autoMixArtwork(miniArtModel, Modifier.fillMaxSize()) else AsyncImage(
                        model = miniArtModel,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // A music video keeps playing in the cover's place, cropped to
                    // it, as the web player's mini player does — at its lowest
                    // height, and only when asked for in Settings. The full player,
                    // when it is up, takes the picture over.
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    ExplicitSongTitle(
                        song = song,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Previous, play, next, as Melo's mini player has them.
            IconButton(
                onClick = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
                modifier = Modifier.size(GLYPH_SLOT),
            ) {
                MiniPlayerPreviousGlyph(
                    tint = MaterialTheme.colorScheme.onBackground
    ,
                )
            }
            Spacer(Modifier.width(TRANSPORT_GAP))
            if (isLoading) {
                Box(
                    Modifier
                        .size(GLYPH_SLOT)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(SPINNER_SIZE),
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                        onPlayPause()
                    },
                    modifier = Modifier
                        .size(GLYPH_SLOT)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(Modifier.width(TRANSPORT_GAP))
            IconButton(
                onClick = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                modifier = Modifier.size(GLYPH_SLOT),
            ) {
                MiniPlayerNextGlyph(
                    tint = MaterialTheme.colorScheme.onBackground
    ,
                )
            }
        }
    }
}

