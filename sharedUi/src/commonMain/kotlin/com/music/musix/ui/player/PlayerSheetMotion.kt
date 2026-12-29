package com.music.musix.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import com.music.musix.platform.nanoTime
import androidx.compose.animation.core.spring
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.musix.ui.components.MiniPlayerPull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * The spring every open and close runs on: critically damped, so it never
 * bounces, with about 0.45s of response — the way Apple Music's player sheet
 * moves. Unlike a timed ease it has no fast end: it leaves briskly and then
 * spends most of its time settling, slower and slower, into place, which is
 * where the eye is following the artwork home.
 */
private const val SLIDE_STIFFNESS = 340f

/** Close enough to stop, in pixels — rather than a spring's whole long tail. */
private const val SLIDE_SETTLED_PX = 0.25f

/** How old the sheet's last movement can be and still count as its speed. */
private const val SHEET_VELOCITY_FRESH_MS = 90f

/** How long a sheet waits to be laid out before an open starts regardless. */
private const val LAYOUT_WAIT_MS = 300L

/**
 * How long after the sheet appears its window gets its exit animation back —
 * long enough that the enter animation it was taken away from has had its
 * chance to start, and not, then, play.
 */
private const val WINDOW_ENTER_MS = 450L

/**
 * Where the player sheet stands while the app moves it, rather than M3.
 *
 * M3's sheet can only be told to show or hide, on its own curve, and has no
 * way to be told where to stand. That covers neither the pull up from the
 * mini player, which has to follow the finger, nor an open and close slow
 * enough to watch the artwork travel. So for all three the sheet is left open
 * and [held] says where its content really is: how far below fully open, in
 * pixels. The content makes up the difference itself ([contentTranslationY]), and
 * the [PlayerDock] reads [position], so the artwork flies the same way however
 * the player is being moved.
 *
 * Opened with [open] from a tap, pulled with [drag] / [release], closed with
 * [close] — which the sheet itself is routed through too, for a drag released
 * low, a back press or a tap on the scrim (see the sheet's `confirmValueChange`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
class PlayerSheetMotion(
    private val scope: CoroutineScope,
    private val dock: PlayerDock,
    private val shown: () -> Boolean,
    private val setShown: (Boolean) -> Unit,
) : MiniPlayerPull {
    /** NaN while the sheet stands where M3 put it. */
    var held by mutableFloatStateOf(Float.NaN)
        private set

    /** Whether the app, not the sheet, is placing the player. */
    val holding: Boolean get() = !held.isNaN()

    /** The sheet, while it is up. Set by the host. */
    var sheet: SheetState? = null

    /** Switches the sheet window's own animations off (true) or back on, while it is up — see [attachWindow]. */
    private var quiet: ((Boolean) -> Unit)? = null
    private var windowRestore: Job? = null

    // When the current pull started and how far the finger has taken it — for
    // a flick whose own release speed came through as nothing: a short, fast
    // swipe can lift with no speed on its last event at all.
    private var pullStartNanos = 0L
    private var pullStartAt = 0f
    private var pullLastNanos = 0L
    private var pullVelocity = 0f

    // How fast the sheet itself was moving under the finger, for a drag on the
    // player released low: M3 asks to hide without saying how fast, and a close
    // from rest hung for a moment before it got going.
    private var sheetSampleAt = Float.NaN
    private var sheetSampleNanos = 0L
    private var sheetVelocity = 0f

    /** Set by the host once the sheet has been laid out at all. */
    var laidOut by mutableStateOf(false)

    /**
     * The window, for its height before the sheet has ever been measured.
     * Held rather than its height read off it: read in composition, that
     * height subscribed the app's whole root to window resizes.
     */
    var windowInfo: WindowInfo? = null

    /** How fast a release has to be, in pixels a second, to be a flick. */
    var flingVelocity = 0f

    private var settle: Job? = null

    /**
     * Whether the player is already on its way down. A second close — back
     * pressed twice, say — restarted the slide from a standstill where it
     * stood, a visible stall halfway home.
     */
    private var closing = false

    private fun travel(): Float =
        dock.sheetTravel.takeIf { it > 0f } ?: (windowInfo?.containerSize?.height ?: 0).toFloat()

    private fun sheetOffset(): Float = try {
        sheet?.requireOffset() ?: Float.NaN
    } catch (_: IllegalStateException) {
        Float.NaN
    }

    /** How far below fully open the player is: what [PlayerDock] is told. */
    fun position(): Float = if (holding) held else sheetOffset()

    /**
     * Sub-pixel vertical translation applied in a GPU `graphicsLayer` so the
     * sheet never triggers full-tree layout passes on 60/120fps frames.
     */
    fun contentTranslationY(): Float {
        val target = held
        val sheetAt = sheetOffset().takeUnless { it.isNaN() } ?: 0f
        if (target.isNaN()) {
            sampleSheet(sheetAt)
            return 0f
        }
        return target - sheetAt
    }

    private fun sampleSheet(at: Float) {
        val now = nanoTime()
        if (!sheetSampleAt.isNaN()) {
            val seconds = (now - sheetSampleNanos) / 1e9f
            if (seconds > 0f) {
                val instant = (at - sheetSampleAt) / seconds
                sheetVelocity = sheetVelocity * 0.4f + instant * 0.6f
            }
        }
        sheetSampleAt = at
        sheetSampleNanos = now
    }

    /** The sheet's speed, if it was still moving a moment ago. */
    private fun recentSheetVelocity(): Float =
        if ((nanoTime() - sheetSampleNanos) / 1e6f < SHEET_VELOCITY_FRESH_MS) sheetVelocity else 0f

    private fun recentPullVelocity(): Float =
        if ((nanoTime() - pullLastNanos) / 1e6f < SHEET_VELOCITY_FRESH_MS) pullVelocity else 0f

    /** A tap on the mini player. */
    fun open() {
        if (shown()) return
        settle?.cancel()
        closing = false
        val travel = travel()
        held = travel
        // Raised already open: [held] is what slides it up.
        setShown(true)
        settle = scope.launch {
            // The sheet's window takes a frame or two to exist. Started before
            // then, the first stretch of the slide would happen to nothing.
            withTimeoutOrNull(LAYOUT_WAIT_MS) { snapshotFlow { laidOut }.first { it } }
            slide(from = travel, to = 0f)
            held = Float.NaN
        }
    }

    /**
     * The sheet's window, from the host as it appears.
     *
     * That window slides and fades itself in and out, and nothing in the app
     * can see it doing so: the player's artwork, placed to the pixel over the
     * mini player's cover, came in from below and left with a copy of itself
     * slipping down out of the cover. So its animations are off for the way in
     * and for every close this makes — and back on in between, so a player
     * closed by anything else (opening an album from it, say) still fades as
     * it always has.
     */
    fun attachWindow(quiet: ((Boolean) -> Unit)?) {
        this.quiet = quiet ?: return
        quiet(true)
        windowRestore?.cancel()
        windowRestore = scope.launch {
            delay(WINDOW_ENTER_MS)
            quiet(false)
        }
    }

    /**
     * Off as a close starts, not as it ends: the change reaches the window
     * manager a little after it is asked for, and asked for on the frame the
     * sheet goes, the exit animation had already been chosen.
     */
    private fun quietWindow() {
        windowRestore?.cancel()
        quiet?.invoke(true)
    }

    /** From the sheet: whatever asked for it to hide, this is how it goes. */
    fun close() {
        if (!shown() || closing) return
        closing = true
        quietWindow()
        settle?.cancel()
        val from = position().takeUnless { it.isNaN() } ?: run {
            dismissQuietly()
            return
        }
        val velocity = if (holding) recentPullVelocity() else recentSheetVelocity()
        held = from
        settle = scope.launch {
            slide(from = from, to = travel(), velocity = velocity.coerceAtLeast(0f))
            dismissQuietly()
        }
    }

    override fun drag(delta: Float) {
        val now = nanoTime()
        if (!holding) {
            // Only upwards starts one, and only from a closed player: a
            // downward drag on the bar has nothing to pull.
            if (delta >= 0f || shown()) return
            settle?.cancel()
            closing = false
            held = travel()
            pullStartAt = held
            pullStartNanos = now
            pullLastNanos = now
            pullVelocity = 0f
            setShown(true)
        }
        settle?.cancel()
        val seconds = ((now - pullLastNanos) / 1e9f).coerceAtLeast(0.001f)
        val instant = delta / seconds
        pullVelocity = pullVelocity * 0.45f + instant * 0.55f
        pullLastNanos = now
        held = (held + delta).coerceIn(0f, travel())
    }

    override fun release(velocity: Float) {
        if (!holding) return
        val travel = travel()
        // The finger's speed as it lifted, or across the whole pull if that
        // was faster — see [pullStartNanos].
        val seconds = (nanoTime() - pullStartNanos) / 1e9f
        val average = if (seconds > 0f) (held - pullStartAt) / seconds else 0f
        val speed = if (abs(average) > abs(velocity)) average else velocity
        val flick = abs(speed) >= flingVelocity
        // A flick decides on its own, either way; otherwise it is where the
        // finger left it.
        val open = if (flick) speed < 0f else held < travel / 2f
        if (!open) {
            closing = true
            quietWindow()
        }
        val from = held
        settle = scope.launch {
            // The finger's own speed goes into the spring, so the player
            // carries on as it was moving and then settles — a flick fast,
            // a slow pull gently.
            slide(from = from, to = if (open) 0f else travel, velocity = speed)
            if (open) held = Float.NaN else dismissQuietly()
        }
    }

    /** From the host, once the sheet has left composition. */
    fun onSheetGone() {
        closing = false
        sheetSampleAt = Float.NaN
        sheetVelocity = 0f
        pullVelocity = 0f
        pullLastNanos = 0L
        settle?.cancel()
        windowRestore?.cancel()
        held = Float.NaN
        laidOut = false
        sheet = null
        quiet = null
    }

    private suspend fun slide(from: Float, to: Float, velocity: Float = 0f) {
        val travel = travel().coerceAtLeast(1f)
        val clampedFrom = from.coerceIn(0f, travel)
        val clampedTo = to.coerceIn(0f, travel)
        val anim = Animatable(clampedFrom, visibilityThreshold = SLIDE_SETTLED_PX)
        anim.updateBounds(lowerBound = 0f, upperBound = travel)
        anim.animateTo(
            targetValue = clampedTo,
            initialVelocity = velocity,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = SLIDE_STIFFNESS,
                visibilityThreshold = SLIDE_SETTLED_PX,
            ),
        ) {
            held = value
        }
        held = clampedTo
    }

    /** Gone — with the window's own exit animation already off (see [quietWindow]). */
    private fun dismissQuietly() {
        quietWindow()
        setShown(false)
    }
}

/**
 * How fast, a second, a mini-player pull has to be moving when the finger
 * lifts to decide open or closed on its own, wherever it got to — see
 * [MiniPlayerPull]. A flick is a whole gesture; only a slow pull is judged by
 * the distance it covered.
 */
val PLAYER_PULL_FLING_VELOCITY = 400.dp

/** M3's own scrim strength, which the player's dim stands in for. */
const val PLAYER_SCRIM_ALPHA = 0.32f

/**
 * The player sheet's shape: square, as [RectangleShape] was, but reaching a
 * whole sheet's height above the sheet's top edge.
 *
 * The sheet's Surface clips its content to this shape, and on the way down to
 * the mini player the artwork travels ahead of the sheet carrying it — up
 * above the sheet's top edge, where a plain rectangle cut it off mid-air,
 * leaving only its lower part to arrive in the bar. Nothing else is drawn
 * outside the sheet (its background is transparent and it casts no shadow),
 * so at rest this is the rectangle it replaces.
 */
object PlayerSheetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, -size.height, size.width, size.height))
}

