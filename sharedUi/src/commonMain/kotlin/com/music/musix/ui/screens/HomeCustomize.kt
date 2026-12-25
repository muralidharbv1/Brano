package com.music.musix.ui.screens

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.ScrollState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.musix.data.YOUR_PLAYLISTS_SECTION
import com.music.musix.data.homeKey
import com.music.musix.data.homeSectionKeys
import com.music.musix.data.mergedHomeOrder
import com.music.musix.data.model.HomeShelf
import com.music.musix.data.settings.AppSettings
import com.music.musix.sharedui.resources.Res
import com.music.musix.sharedui.resources.done
import com.music.musix.sharedui.resources.drag_to_reorder
import com.music.musix.sharedui.resources.home_customize
import com.music.musix.sharedui.resources.home_customize_body
import com.music.musix.sharedui.resources.home_customize_button
import com.music.musix.sharedui.resources.home_customize_hidden
import com.music.musix.sharedui.resources.home_customize_hidden_empty
import com.music.musix.sharedui.resources.home_customize_reset
import com.music.musix.sharedui.resources.home_customize_shown
import com.music.musix.sharedui.resources.home_customize_shown_empty
import com.music.musix.sharedui.resources.home_source_library
import com.music.musix.sharedui.resources.home_source_youtube
import com.music.musix.sharedui.resources.home_your_playlists
import org.jetbrains.compose.resources.stringResource

private val CustomizeGroupShape = RoundedCornerShape(26.dp)
private val CustomizeThumbShape = RoundedCornerShape(10.dp)
private val CustomizeRemoveRed = Color(0xFFFF3B30)
private val CustomizeAddGreen = Color(0xFF34C759)
private val CustomizeRowHeight = 62.dp

/**
 * The capsule at the end of Home's feed that opens [HomeCustomizeSheet] (Melo's ForYouCustomizePill): theme-coloured type on
 * a frosted glass capsule with a soft glow around it.
 */
@Composable
internal fun HomeCustomizePill(onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface // dark text in light mode, white in dark
    Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .height(48.dp)
                .clip(CircleShape)
                .background(ink.copy(alpha = 0.14f))
                .border(
                    0.8.dp,
                    Brush.verticalGradient(listOf(ink.copy(alpha = 0.55f), ink.copy(alpha = 0.10f))),
                    CircleShape,
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(Res.string.home_customize_button),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

/** One row of the sheet: a section, where it comes from, and a picture of it. */
private class SectionEntry(
    val key: String,
    val title: String,
    val source: String,
    val imageUrl: String?,
    val icon: ImageVector,
    /** Kept for the row's drawing; every section now reaches Home. */
    val available: Boolean = true,
)

/**
 * Customize Home, laid out as Melo's Customize For You: the shown sections in an inset group, dragged by their
 * handles into order and taken off with the red button; the hidden ones under them, put back with the green one.
 * Each change is kept at once, so the feed behind the sheet follows along.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeCustomizeSheet(
    shelves: List<HomeShelf>,
    onDismiss: () -> Unit,
) {
    val order by AppSettings.homeSectionOrder.collectAsStateWithLifecycle()
    val hidden by AppSettings.homeHiddenSections.collectAsStateWithLifecycle()
    val youtube = stringResource(Res.string.home_source_youtube)
    val library = stringResource(Res.string.home_source_library)
    val layaTitles = mapOf(
        YOUR_PLAYLISTS_SECTION to stringResource(Res.string.home_your_playlists),
    )
    val byKey = shelves.groupBy { it.homeKey }
    val entries = shelves.homeSectionKeys(order).map { key ->
        val shelf = byKey[key]?.firstOrNull()
        SectionEntry(
            key = key,
            title = layaTitles[key] ?: shelf?.title ?: key,
            source = if (key == YOUR_PLAYLISTS_SECTION || shelf?.title.equals("Recents", ignoreCase = true)) {
                library
            } else {
                youtube
            },
            imageUrl = shelf?.items?.firstNotNullOfOrNull { it.thumbnailUrl },
            icon = when (key) {
                YOUR_PLAYLISTS_SECTION -> Icons.AutoMirrored.Rounded.QueueMusic
                else -> Icons.Rounded.ViewAgenda
            },
        )
    }
    val shown = entries.filter { it.key !in hidden }
    val hiddenEntries = entries.filterNot { it.key !in hidden }
    fun save(newShown: List<SectionEntry>, newHidden: Set<String>) {
        val keys = newShown.map { it.key } + entries.map { it.key }.filterNot { k -> newShown.any { it.key == k } }
        AppSettings.setHomeSections(mergedHomeOrder(keys, order), newHidden)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.home_customize),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.done), fontWeight = FontWeight.SemiBold) }
        }
        val scroll = rememberScrollState()
        var viewport by remember { mutableStateOf<Rect?>(null) }
        Column(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { viewport = it.boundsInWindow() }
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                stringResource(Res.string.home_customize_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 20.dp),
            )

            CustomizeGroupCaption(stringResource(Res.string.home_customize_shown))
            CustomizeSectionGroup {
                if (shown.isEmpty()) {
                    CustomizeEmptyRow(stringResource(Res.string.home_customize_shown_empty))
                } else {
                    DragReorderColumn(
                        items = shown,
                        key = { it.key },
                        scroll = scroll,
                        viewport = { viewport },
                        onSettle = { save(it, hidden) },
                    ) { index, entry, dragging, handle ->
                        CustomizeSectionRow(
                            entry = entry,
                            divider = index > 0,
                            lifted = dragging,
                            toggle = {
                                CustomizeToggleButton(CustomizeRemoveRed, plus = false) { save(shown - entry, hidden + entry.key) }
                            },
                            trailing = {
                                Box(handle.size(44.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.DragHandle,
                                        stringResource(Res.string.drag_to_reorder),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            CustomizeGroupCaption(stringResource(Res.string.home_customize_hidden))
            CustomizeSectionGroup {
                if (hiddenEntries.isEmpty()) {
                    CustomizeEmptyRow(stringResource(Res.string.home_customize_hidden_empty))
                } else {
                    hiddenEntries.forEachIndexed { index, entry ->
                        key(entry.key) {
                            CustomizeSectionRow(
                                entry = entry,
                                divider = index > 0,
                                lifted = false,
                                dimmed = false,
                                onClick = null,
                                toggle = {
                                    CustomizeToggleButton(CustomizeAddGreen, plus = true, enabled = entry.available) {
                                        save(shown + entry, hidden - entry.key)
                                    }
                                },
                                trailing = { Spacer(Modifier.width(12.dp)) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            CustomizeSectionGroup {
                Text(
                    stringResource(Res.string.home_customize_reset),
                    color = CustomizeRemoveRed,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { AppSettings.setHomeSections(emptyList(), emptySet()) }
                        .padding(vertical = 15.dp),
                )
            }
        }
    }
}

@Composable
private fun CustomizeGroupCaption(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, bottom = 7.dp),
    )
}

@Composable
private fun CustomizeSectionGroup(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CustomizeGroupShape,
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column { content() }
    }
}

@Composable
private fun CustomizeEmptyRow(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    )
}

@Composable
private fun CustomizeSectionRow(
    entry: SectionEntry,
    divider: Boolean,
    lifted: Boolean,
    toggle: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    dimmed: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(if (lifted) Modifier.background(colors.surfaceContainerHighest, CustomizeGroupShape) else Modifier),
    ) {
        if (divider && !lifted) {
            HorizontalDivider(
                Modifier.padding(start = 16.dp + 24.dp + 12.dp + 40.dp + 12.dp),
                color = colors.onSurface.copy(alpha = 0.12f),
            )
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = CustomizeRowHeight).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            toggle()
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CustomizeThumbShape)
                    .background(colors.primary.copy(alpha = 0.16f))
                    .graphicsLayer { alpha = if (dimmed) 0.5f else 1f },
                contentAlignment = Alignment.Center,
            ) {
                if (entry.imageUrl != null) {
                    AsyncImage(
                        model = entry.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp),
                    )
                } else {
                    Icon(entry.icon, null, tint = colors.primary, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface.copy(alpha = if (dimmed) 0.5f else 1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    entry.source,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trailing()
        }
    }
}

/** The round red "remove" or green "add" control at the start of a row. */
@Composable
private fun CustomizeToggleButton(color: Color, plus: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (enabled) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(Modifier.width(11.dp).height(2.dp).background(Color.White, CircleShape))
        if (plus) Box(Modifier.width(2.dp).height(11.dp).background(Color.White, CircleShape))
    }
}

/**
 * Rows dragged by their handle into a new order.
 *
 * One remember block owns ALL drag state, created once per sheet. The order
 * the user sees is [ReorderState.live] and nothing else: the parent list
 * flows in through [ReorderState.syncFrom] only while idle, and a finished
 * drag writes back through [ReorderState].settle, which reads the latest
 * callback. There is no second copy of the order anywhere, so the screen
 * and the saved order can never disagree, and no hide/show (or any other
 * save) can strand a drag on a stale list.
 *
 * Each row's handle detector is created for that row's key. When the row
 * moves, Compose moves its keyed subtree - detector, remembered position
 * and all - to the new place. The detector does not touch [remember]ed
 * values from its launch in any other row, so a later drag always starts
 * from the item under the finger.
 *
 * Rows are equal height, so the dragged row trades places with a neighbour
 * once it has come more than half a row past it. Held near the top or bottom
 * of [viewport], the list scrolls along with it.
 */
@Composable
private fun <T> DragReorderColumn(
    items: List<T>,
    key: (T) -> Any,
    scroll: ScrollState,
    viewport: () -> Rect?,
    onSettle: (List<T>) -> Unit,
    row: @Composable (index: Int, item: T, dragging: Boolean, handle: Modifier) -> Unit,
) {
    // One holder, made once. The gesture detector closes over this object and
    // reads fresh fields every event; recreating it (the old
    // remember(items.map(key))) left the detector mutating a list the screen
    // no longer showed - first drag fine, every later drag broken.
    val state = remember { ReorderState<T>() }
    state.syncFrom(items, key)

    LaunchedEffect(state.draggedId) {
        val id = state.draggedId ?: return@LaunchedEffect
        while (true) {
            withFrameNanos {}
            val area = viewport() ?: continue
            if (state.pointerY.isNaN() || state.rowPx <= 0f) continue
            val step = when {
                state.pointerY < area.top + state.rowPx -> -MAX_STEP_PX * ((area.top + state.rowPx - state.pointerY) / state.rowPx)
                state.pointerY > area.bottom - state.rowPx -> MAX_STEP_PX * ((state.pointerY - (area.bottom - state.rowPx)) / state.rowPx)
                else -> 0f
            }.coerceIn(-MAX_STEP_PX, MAX_STEP_PX)
            if (step == 0f) continue
            val moved = scroll.scrollBy(step)
            if (moved != 0f) {
                // Content slid under a still finger: the held row follows the finger.
                state.dragBy(moved, key)
            }
        }
    }

    Column(verticalArrangement = Arrangement.Top) {
        state.live.forEachIndexed { index, item ->
            val id = key(item)
            key(id) {
                val dragging = state.draggedId == id
                var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                Box(
                    Modifier
                        .zIndex(if (dragging) 1f else 0f)
                        .onSizeChanged { state.rowPx = it.height.toFloat() }
                        .graphicsLayer { translationY = if (dragging) state.offset else 0f },
                ) {
                    row(
                        index,
                        item,
                        dragging,
                        Modifier
                            .onGloballyPositioned { handleCoords = it }
                            .pointerInput(id) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        state.startDrag(id, key)
                                        state.pointerY = handleCoords?.takeIf { it.isAttached }?.localToWindow(start)?.y ?: Float.NaN
                                    },
                                    onDrag = { change, delta ->
                                        change.consume()
                                        state.dragBy(delta.y, key)
                                        state.pointerY = handleCoords?.takeIf { it.isAttached }?.localToWindow(change.position)?.y ?: state.pointerY
                                    },
                                    onDragEnd = { state.settle(onSettle) },
                                    onDragCancel = { state.cancel() },
                                )
                            },
                    )
                }
            }
        }
    }
}

private const val MAX_STEP_PX = 40f

/**
 * All state for one [DragReorderColumn], behind one object so the gesture
 * detector, which is launched once and lives across recompositions, always
 * acts on the order the screen is showing right now.
 */
private class ReorderState<T> {
    var live: List<T> by mutableStateOf(emptyList())
    var draggedId: Any? by mutableStateOf(null)
    var offset: Float by mutableFloatStateOf(0f)
    var rowPx: Float by mutableFloatStateOf(0f)
    var pointerY: Float by mutableFloatStateOf(Float.NaN)

    // The order the drag started from, so a cancelled drag restores exactly
    // that - not whatever the parent happens to hold by then.
    private var dragStartOrder: List<T> = emptyList()

    /** Adopt the parent's list when no drag is running. While dragging, [live] alone owns the order. */
    fun syncFrom(items: List<T>, key: (T) -> Any) {
        if (draggedId != null) return
        if (items.map(key) == live.map(key)) return
        live = items
    }

    fun startDrag(id: Any, key: (T) -> Any) {
        // Defensive: if a previous drag never settled, its order is the truth
        // now - adopt the parent's list first only when idle.
        syncFrom(live, key)
        dragStartOrder = live
        draggedId = id
        offset = 0f
        pointerY = Float.NaN
    }

    /** Move the held row by [delta] px, trading places past the halfway point. */
    fun dragBy(delta: Float, key: (T) -> Any) {
        val id = draggedId ?: return
        offset += delta
        if (rowPx <= 0f) return
        while (true) {
            val at = live.indexOfFirst { key(it) == id }
            if (at < 0) return
            if (offset > rowPx / 2 && at < live.lastIndex) {
                live = live.toMutableList().apply { add(at + 1, removeAt(at)) }
                offset -= rowPx
            } else if (offset < -rowPx / 2 && at > 0) {
                live = live.toMutableList().apply { add(at - 1, removeAt(at)) }
                offset += rowPx
            } else {
                return
            }
        }
    }

    /** End the drag: keep the new order locally and hand it to the parent to save. */
    fun settle(onSettle: (List<T>) -> Unit) {
        val settled = live
        draggedId = null
        offset = 0f
        pointerY = Float.NaN
        onSettle(settled)
    }

    /** End the drag without saving: back to the order it started from. */
    fun cancel() {
        live = dragStartOrder
        draggedId = null
        offset = 0f
        pointerY = Float.NaN
    }
}
