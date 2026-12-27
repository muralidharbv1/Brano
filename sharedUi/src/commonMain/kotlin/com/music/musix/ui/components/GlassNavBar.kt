/*
 * The bar's structure and its inline/expanded behaviour are
 * EchoMusicApp/Echo-Music's AppFloatingNavBar + FloatingMiniPlayer (GPL-3.0),
 * over the FloatingTabBar vendored in [com.music.musix.ui.components.floatingtabbar].
 * MusiX's own tabs, song model, transport and haptics are wired through it in
 * place of Echo's Screens routing and PlayerConnection.
 */
@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.music.musix.ui.components

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import org.jetbrains.compose.resources.stringResource
import com.music.musix.sharedui.resources.Res
import com.music.musix.sharedui.resources.pause
import com.music.musix.sharedui.resources.play
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.music.musix.data.model.ROW_ART_PX
import com.music.musix.data.model.Song
import com.music.musix.data.model.artworkAt
import com.music.musix.ui.components.floatingtabbar.FloatingTabBar
import com.music.musix.ui.components.floatingtabbar.FloatingTabBarDefaults
import com.music.musix.ui.components.floatingtabbar.FloatingTabBarScrollConnection
import com.music.musix.ui.haptics.Haptic
import com.music.musix.ui.haptics.rememberHaptics
import com.music.musix.ui.player.PlayerDock
import com.music.musix.ui.player.LocalMiniAutoMixArtwork
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

/**
 * The liquid glass navigation bar: the iOS 26 shape where the now playing
 * controls and the tabs are one component rather than two stacked bars.
 *
 * Expanded, it is a full width now playing pill sitting over the tab pill, with
 * Search as the pill's last tab. Scrolling down collapses it inline — the tabs
 * fold down to just the selected one, the now playing controls narrow into the
 * gap between it and Search, and the whole thing becomes a single row the width
 * of the screen. Scrolling back up expands it. The fold is driven by
 * [scrollConnection], which the page's scroll has to be dispatched into for any
 * of this to move; see MainActivity's `nestedScroll`.
 *
 * Every surface here samples the app backdrop through [Modifier.liquidGlass], so
 * this is only ever used where that is supported and switched on — off either,
 * MainActivity draws [MiniPlayer] and [FloatingBottomBar] instead.
 *
 * [song] null means nothing is playing, and the accessory is simply absent: the
 * bar is then the tab pill and Search alone, and the collapse still works.
 */
@Composable
fun GlassNavBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    /** Where the player's artwork lands when it closes into this bar. */
    dock: PlayerDock? = null,
    /** Dragging the bar's player up into the full player. */
    pull: MiniPlayerPull? = null,
    /** Live playback fraction (0f..1f), read strictly inside draw so ticks never recompose. */
    progress: (() -> Float)? = null,
    modifier: Modifier = Modifier,
) {
    // Held for the same reason [tabs] is. The glass factory below closes over
    // this shape, and a fresh RoundedCornerShape each pass means a fresh factory
    // lambda, which the tab bar sees as a changed argument and recomposes on.
    val pillShape = remember { RoundedCornerShape(28.dp) }
    val itemShape = remember { RoundedCornerShape(22.dp) }
    val contentColor = glassContentColor()
    val selectedColor = contentColor
    val unselectedColor = contentColor.copy(alpha = 0.56f)
    val haptics = rememberHaptics()

    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val standaloneIndex = tabs.lastIndex

    val barTint = glassBarTint()
    val glassSurface: @Composable () -> Modifier = { Modifier.liquidGlass(shape = pillShape, surfaceTint = barTint) }

    FloatingTabBar(
        selectedTabKey = selectedIndex,
        scrollConnection = scrollConnection,
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = BAR_GUTTER)
            .padding(bottom = 6.dp)
            .fillMaxWidth(),
        tabBarContentModifier = glassSurface,
        inlineAccessory = song?.let { current ->
            { accessoryModifier, _ ->
                GlassNowPlaying(
                    song = current,
                    isInline = true,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    contentColor = contentColor,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onExpand = onExpand,
                    dock = dock,
                    pull = pull,
                    progress = null,
                    modifier = accessoryModifier.then(glassSurface()),
                )
            }
        },
        expandedAccessory = song?.let { current ->
            { accessoryModifier, _ ->
                GlassNowPlaying(
                    song = current,
                    isInline = false,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    contentColor = contentColor,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onExpand = onExpand,
                    dock = dock,
                    pull = pull,
                    progress = progress,
                    modifier = accessoryModifier.fillMaxWidth().then(glassSurface()),
                )
            }
        },
        colors = FloatingTabBarDefaults.colors(
            backgroundColor = Color.Transparent,
            accessoryBackgroundColor = Color.Transparent,
            indicatorColor = glassIndicatorColor(),
        ),
        shapes = FloatingTabBarDefaults.shapes(
            tabBarShape = pillShape,
            tabShape = itemShape,
            standaloneTabShape = itemShape,
            accessoryShape = RoundedCornerShape(26.dp),
        ),
        elevations = FloatingTabBarDefaults.elevations(
            inlineElevation = 0.dp,
            expandedElevation = 0.dp,
        ),
        sizes = FloatingTabBarDefaults.sizes(
            tabBarContentPadding = PaddingValues(PILL_INSET),
            tabExpandedContentPadding = PaddingValues(vertical = TAB_VERTICAL_PADDING),
        ),
        contentKey = remember(selectedIndex, tabs, contentColor, selectedColor) {
            listOf(selectedIndex, tabs, contentColor, selectedColor)
        },
        mergeStandaloneWhenExpanded = true,
    ) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = index == selectedIndex
            val tint = if (isSelected) selectedColor else unselectedColor
            val onClick = {
                if (!isSelected) haptics.play(Haptic.Select)
                currentOnTabSelected(index)
            }
            val icon = @Composable {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = tint,
                    modifier = Modifier.size(24.dp),
                )
            }
            val title = @Composable {
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // The library's Tab stacks the glyph and the label
                    // with nothing between them; the plain bar spaces
                    // them, and this is where that gap goes.
                    modifier = Modifier.padding(top = TAB_ICON_LABEL_GAP),
                )
            }
            if (index == standaloneIndex) {
                // Titled for the expanded bar, where it is the pill's last tab.
                standaloneTab(key = index, icon = icon, onClick = onClick, title = title)
            } else {
                tab(key = index, icon = icon, title = title, onClick = onClick)
            }
        }
    }
}

/**
 * The now playing controls docked into [GlassNavBar] as its accessory.
 *
 * Two densities of the same row rather than two components, so the shared
 * element carrying it between the bar's states has one thing to interpolate:
 * [isInline] narrows the artwork, drops the artist line and drops the skip
 * button, which is what makes it fit the collapsed row's height.
 *
 * The content is [MiniPlayer]'s — same artwork, same transport, same haptics —
 * and not Echo's, which reaches into a player connection this app doesn't have.
 * The press response is Echo's, and belongs to the glass rather than the row:
 * a surface you can push on is the whole point of the material.
 */
@Composable
private fun GlassNowPlaying(
    song: Song,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    contentColor: Color,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    progress: (() -> Float)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val pressSource = remember { MutableInteractionSource() }
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "accessoryPressScale",
    )

    // Expanded, this is the mini player, so it takes the mini player's sizes —
    // the same 46dp cover and 66dp height [MiniPlayer] has.
    val artSize = if (isInline) 32.dp else 46.dp
    // Collapsed, the cover is a circle, as in the iOS 26 bar: it sits at the
    // round end of a pill and echoes it. Expanded it keeps its rounded square.
    // Half the size rather than a percent so the player, flying its artwork
    // into this cover as it closes, can round off into the same radius it
    // lands on — see [playerDockArt].
    val artCorner = if (isInline) artSize / 2 else 14.dp
    val glyphSlot = if (isInline) 32.dp else 44.dp
    val glyphSize = if (isInline) 24.dp else 36.dp
    // What a track swipe moves: the cover and the lines beside it, not the bar.
    val swipe = rememberMiniPlayerSwipeState()

    Box(
        // Inline, the accessory is stretched to the row's height by the tab bar
        // (`fillMaxHeight` on a row measured at IntrinsicSize.Max), and this row
        // is shorter than that — the tab pill beside it, with a 25dp glyph in
        // 10dp of padding, is the tallest thing in the row and sets the height.
        // A Box defaults to TopStart, so the artwork and the transport sat a
        // couple of dp above the pill's centre line. Expanded the Box wraps its
        // content, so centring is a no-op there.
        contentAlignment = Alignment.Center,
        // The gestures and the tap belong to the whole glass surface, not the
        // row centred in it. Inline, that row is shorter than the pill it sits
        // in, and a pull started in the strip above or below it went nowhere —
        // on a bar only 45dp tall to begin with.
        modifier = Modifier
            // Outside the press scale, which it lifts along with everything else.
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
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(modifier)
            .then(
                if (!isInline && progress != null) {
                    val latestProgress by rememberUpdatedState(progress)
                    val smoothProgress = remember { Animatable(0f) }
                    LaunchedEffect(song.videoId) { smoothProgress.snapTo(0f) }
                    LaunchedEffect(song.videoId, isLoading, isPlaying) {
                        if (isLoading) return@LaunchedEffect
                        snapshotFlow { latestProgress().coerceIn(0f, 1f) }
                            .distinctUntilChanged()
                            .collectLatest { target ->
                                val delta = abs(target - smoothProgress.value)
                                if (delta < 0.0005f) return@collectLatest
                                val isJump = delta >= 0.03f
                                val dur = if (isJump) 1250 else 220
                                val ease = if (isJump) {
                                    androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                } else {
                                    LinearEasing
                                }
                                smoothProgress.animateTo(target, tween(dur, easing = ease))
                            }
                    }
                    Modifier.drawWithContent {
                        drawContent()
                        val inset = 22.dp.toPx()
                        val trackWidth = (size.width - inset * 2f).coerceAtLeast(0f)
                        if (trackWidth > 0f) {
                            val barH = 2.dp.toPx()
                            val y = size.height - barH - 2.5.dp.toPx()
                            val radius = CornerRadius(barH / 2f)
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.12f),
                                topLeft = Offset(inset, y),
                                size = Size(trackWidth, barH),
                                cornerRadius = radius,
                            )
                            val fraction = smoothProgress.value.coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.92f),
                                    topLeft = Offset(inset, y),
                                    size = Size((trackWidth * fraction).coerceAtLeast(barH), barH),
                                    cornerRadius = radius,
                                )
                            }
                        }
                    }
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = pressSource,
                indication = null,
                onClick = onExpand,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (isInline) 8.dp else 14.dp,
                    vertical = if (isInline) 4.dp else 10.dp,
                ),
        ) {
            // The swiping half: the cover and the lines beside it slide and fade
            // as one piece under a track swipe, while the bar and its transport
            // stay put. Off the gesture's own state, so nothing recomposes.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .then(Modifier.graphicsLayer { clip = true })
                    .miniPlayerSwipeContent(swipe),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(artSize)
                        // Whichever of the two densities is on screen is the one
                        // the player flies to: only one is composed at rest.
                        .playerDockArt(dock, artCorner)
                        .clip(RoundedCornerShape(artCorner))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    val miniArtModel = song.thumbnailUrl?.artworkAt(ROW_ART_PX)
                    // AutoMix's artwork transition, where the host provides it.
                    val autoMixArtwork = LocalMiniAutoMixArtwork.current
                    if (autoMixArtwork != null) autoMixArtwork(miniArtModel, Modifier.matchParentSize()) else AsyncImage(
                        model = miniArtModel,
                        contentDescription = null,
                        // A music video's frame is 16:9: cropped to the square, as every other cover is.
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Spacer(Modifier.width(if (isInline) 8.dp else 12.dp))
                if (isInline) {
                    Text(
                        text = song.title,
                        // The same size the expanded row sets it in. Collapsing the
                        // bar drops the artist line and the skip button, not the
                        // title's weight in the row — a title that shrank as well
                        // would read as a different component rather than the same
                        // one folded up, and the shared element carrying it between
                        // the two states has one less thing to interpolate.
                        //
                        // It costs nothing in height: the row is stretched to the
                        // tab pill's 45dp either way, and titleMedium's line box
                        // still clears the 32dp artwork beside it.
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor,
                        // The inline row shares its width with the tab pill and the
                        // Search circle, so most titles will not fit at this size.
                        // Cut with an ellipsis rather than wrapped or scaled.
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Column(Modifier.weight(1f)) {
                        ExplicitSongTitle(
                            song = song,
                            style = MaterialTheme.typography.titleMedium,
                            color = contentColor,
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // Previous, play, next, as Melo's mini player has them. Dropped inline with next.
            if (!isInline) {
                IconButton(
                    onClick = {
                        haptics.play(Haptic.SkipPrevious)
                        onPrevious()
                    },
                    enabled = true,
                    modifier = Modifier.size(glyphSlot),
                ) {
                    MiniPlayerPreviousGlyph(
                        tint = contentColor,
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            if (isLoading) {
                Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = contentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(if (isInline) 18.dp else 22.dp),
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                        onPlayPause()
                    },
                    modifier = Modifier.size(glyphSlot),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                        tint = contentColor,
                        modifier = Modifier.size(glyphSize),
                    )
                }
            }
            // Dropped inline: the collapsed row is sharing its width with the
            // tab pill and the Search circle, and the title is what has to
            // survive that, not a second transport button.
            if (!isInline) {
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        haptics.play(Haptic.SkipNext)
                        onNext()
                    },
                    enabled = true,
                    modifier = Modifier.size(glyphSlot),
                ) {
                    MiniPlayerNextGlyph(
                        tint = contentColor,
                    )
                }
            }
        }
    }
}
