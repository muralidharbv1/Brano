package com.music.musix.ui.components

import com.music.musix.platform.nanoTime
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced

/**
 * One held row or card: where it sat on screen, and what it looked like.
 *
 * The pop never uses a screen picture. A partly visible card would lift
 * cropped. Instead the hold carries the cover's own image URL, its real
 * size, and its name. The menu loads the cover directly from that URL, so
 * full and partly visible cards pop the same, and the name shows with it.
 */
@Stable
class HeldItem internal constructor(
    /** The item's bounds in window coordinates, used only as the pop start point. */
    val bounds: Rect,
    /**
     * The cover alone, in window coordinates: its real size and its start
     * point. Null when the item has no cover of its own.
     */
    val coverBounds: Rect? = null,
    /** The cover image URL, loaded directly by the pop. */
    val coverUrl: String? = null,
    /** The cover size in the same units as [coverBounds], used when the laid-out size is clipped. */
    val coverSizePx: Int = 0,
    /** The name shown under the popped cover. Null shows no name. */
    val title: String? = null,
    /** The smaller line under the name. Null shows no second line. */
    val subtitle: String? = null,
) {
    var image: ImageBitmap? by mutableStateOf(null)
        internal set
}

/**
 * The last hold, for a menu that wants to lift the held item out of its list
 * rather than slide a sheet up from the bottom.
 *
 * Only a *hold* records anything. The ⋮ on the same row opens the same menu
 * through the same callback, and that path has to keep opening the sheet — so
 * the menu's host asks [consume] whether this particular opening came from a
 * finger held on an item, and gets null for everything else.
 *
 * A single slot rather than state threaded through every list: only one item
 * can be held at a time, and the host reads it in the same call stack the hold
 * fired in. The timestamp is the guard against a hold whose host never asked —
 * Downloads' multi-select, or the desktop build — being claimed later by an
 * unrelated tap on a ⋮.
 */
object LongPressOrigin {
    private var held: HeldItem? = null
    private var recordedAt = 0L

    internal fun record(item: HeldItem) {
        held = item
        recordedAt = nanoTime()
    }

    /** The item this opening was a hold on, or null when it wasn't a hold. */
    fun consume(): HeldItem? {
        val item = held?.takeIf { nanoTime() - recordedAt < FRESH_NANOS }
        held = null
        return item
    }

    private const val FRESH_NANOS = 500_000_000L
}

/**
 * [combinedClickable] that also tells [LongPressOrigin] what was held.
 *
 * Nothing is paid until a hold actually lands: the coordinates are kept by
 * reference, and the item's drawing is recorded once, on the frame after the
 * hold, into a layer that is turned into a bitmap and released. The recording
 * sits inside the click's own ripple, so the picture is of the item and not of
 * the press highlight over it.
 *
 * [coverBounds] gives the cover inside the item. [coverUrl] is the cover
 * image itself, and [title] is the name shown under the popped cover.
 * The pop loads [coverUrl] directly. It never depends on how much of the
 * item is visible on screen.
 *
 * Nothing is drawn or recorded until a hold lands. A normal tap does no
 * extra work.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.longPressMenuClickable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    enabled: Boolean = true,
    coverBounds: Rect? = null,
    coverUrl: String? = null,
    coverSizePx: Int = 0,
    title: String? = null,
    subtitle: String? = null,
): Modifier {
    val capture = remember { HoldCapture() }
    val longClick = onLongClick?.let { held ->
        {
            capture.coordinates?.takeIf { it.isAttached }?.let { coordinates ->
                val itemBounds = coordinates.boundsInWindow()
                val cover = coverBounds?.takeIf {
                    it.width > 0f && it.height > 0f &&
                        it.left >= itemBounds.left - 1f &&
                        it.top >= itemBounds.top - 1f &&
                        it.right <= itemBounds.right + 1f &&
                        it.bottom <= itemBounds.bottom + 1f
                }
                val item = HeldItem(
                    bounds = itemBounds,
                    coverBounds = cover,
                    coverUrl = coverUrl,
                    coverSizePx = coverSizePx,
                    title = title,
                    subtitle = subtitle,
                )
                LongPressOrigin.record(item)
            }
            held()
        }
    }
    return this
        .onPlaced { capture.coordinates = it }
        .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = longClick)
}

private class HoldCapture {
    var coordinates: LayoutCoordinates? = null
}
