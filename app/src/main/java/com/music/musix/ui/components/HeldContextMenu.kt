package com.music.musix.ui.components

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.music.musix.data.settings.AppSettings
import kotlin.math.roundToInt

/** How much larger than itself a held item pops when it lifts — see the layout below. */
private const val POP_SCALE = 1.12f

/**
 * The menu a *held* item lifts into, in the shape Apple Music uses: the item
 * itself pops out of its list, the page behind it blurs, and the actions hang
 * off it.
 *
 * What lifts is the item exactly as it was drawn — see [HeldItem] — so a
 * grid tile comes up as that tile and a search row as that row. It sits on a
 * frosted plate so it reads as picked up rather than pasted over the blur.
 *
 * Only a hold opens this. The ⋮ keeps opening the bottom sheet — a tap on a
 * small button is a request for the full menu, while a hold on the item itself
 * is a gesture about *that item*, answered where the finger is.
 *
 * [item] and [held] come and go together: non-null while the menu is wanted,
 * null once anything has closed it. The last pair is kept here so the menu can
 * play its way back into the list after the caller has already let go of it.
 *
 * Both of the app's accessibility switches are honoured: "Reduce animation"
 * (or the system's animator scale at zero) turns the lift into a short fade
 * with nothing moving, and "Reduce dynamic blur" swaps the blurred page for a
 * plain dimming scrim, which is also the cost that setting exists to remove.
 */
@Composable
fun <T : Any> HeldContextMenu(
    item: T?,
    held: HeldItem?,
    onDismiss: () -> Unit,
    /** Tapping the lifted item — open what it stands for. Null leaves it inert. */
    onPreviewClick: ((T) -> Unit)?,
    actions: @Composable (T) -> Unit,
) {
    val requested = if (item != null && held != null) item to held else null
    var last by remember { mutableStateOf<Pair<T, HeldItem>?>(null) }
    if (requested != null && requested != last) {
        SideEffect { last = requested }
    }
    val shown = requested ?: last ?: return
    val (menuItem, heldItem) = shown
    val open = requested != null

    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = appReduceAnimation || systemAnimationsOff
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()

    val progress = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) {
            progress.animateTo(
                1f,
                if (reduceMotion) {
                    tween(durationMillis = 140, easing = LinearEasing)
                } else {
                    // Under-damped on purpose: the small overshoot is the "pop"
                    // of the item coming off the page.
                    spring(dampingRatio = 0.72f, stiffness = 420f)
                },
            )
        } else {
            progress.animateTo(
                0f,
                tween(durationMillis = if (reduceMotion) 110 else 230, easing = FastOutSlowInEasing),
            )
            last = null
        }
    }

    BackHandler(enabled = open, onBack = onDismiss)

    // The pop is built from the item itself, never from a screen picture:
    // the cover image loads from its own URL, at its real size, with
    // its name under it. A partly visible card pops full and clear.
    val coverRect = heldItem.coverBounds
    val hasCover = coverRect != null && heldItem.coverUrl != null
    // One common pop size for every cover, on every screen. The size never
    // comes from the held card: a big hero card, a small shelf card and a
    // card cut off at the screen edge all pop at this same size. The held
    // cover bounds only set where the pop starts its travel from.
    val popCoverDp = 216.dp
    val naturalCoverPx = with(LocalDensity.current) { popCoverDp.roundToPx() }.coerceAtLeast(1)
    val coverOnly = hasCover || naturalCoverPx <= heldItem.bounds.height
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val plate = if (dark) Color(0xFF0A0A0A) else Color.White
    val plateColor = if (coverOnly) Color.Transparent else plate
    val hairline = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    val scrimColor = if (dark) Color.Black.copy(alpha = 0.62f) else Color.Black.copy(alpha = 0.36f)
    val cardShape = RoundedCornerShape(20.dp)
    val menuShape = RoundedCornerShape(16.dp)
    val platePadding = if (coverOnly) 0.dp else 8.dp

    val insets = WindowInsets.safeDrawing
    var overlayOffset by remember { mutableStateOf(Offset.Zero) }

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOffset = it.positionInWindow() }
            // Once it is on its way out nothing on it answers any more — a
            // second tap on a row mid-exit would run its action twice.
            .then(if (open) Modifier else Modifier.pointerInput(Unit) { swallowAll() }),
        content = {
            // The page, pushed back. One alpha fades the whole of it rather
            // than a blur radius being animated per frame.
            val backdropAlpha = { progress.value.coerceIn(0f, 1f) }
            Spacer(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropAlpha() }
                    .background(scrimColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = open,
                        onClick = onDismiss,
                    ),
            )
            // The held item, on its plate. Sized by the layout below to the
            // item's own bounds plus the plate's margin.
            Box(
                Modifier
                    // The shadow belongs to whatever is opaque. With a plate it is
                    // the plate's shape; without one the card is wider than the
                    // cover, and a shadow of that wider box shows as a grey band
                    // around the cover. The cover carries its own shadow instead.
                    .then(if (reduceMotion || coverOnly) Modifier else Modifier.shadow(20.dp, cardShape, clip = false))
                    .pointerInput(Unit) {}
                    .clip(cardShape)
                    .background(plateColor)
                    .then(if (coverOnly) Modifier else Modifier.border(0.5.dp, hairline, cardShape))
                    .then(
                        if (onPreviewClick != null) {
                            Modifier.clickable(enabled = open) { onPreviewClick(menuItem) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(platePadding),
            ) {
                val coverDp = with(LocalDensity.current) { naturalCoverPx.toDp() }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (heldItem.coverUrl != null) {
                        val context = LocalContext.current
                        val request = remember(heldItem.coverUrl) {
                            ImageRequest.Builder(context)
                                .data(heldItem.coverUrl)
                                .size(720)
                                .crossfade(true)
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .then(
                                    if (reduceMotion || !coverOnly) Modifier
                                    else Modifier.shadow(18.dp, cardShape, clip = true),
                                )
                                .clip(cardShape)
                                .size(coverDp),
                        )
                    }
                    heldItem.title?.takeIf { it.isNotBlank() }?.let { titleText ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().basicMarquee(),
                        )
                    }
                    heldItem.subtitle?.takeIf { it.isNotBlank() }?.let { subtitleText ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Column(
                Modifier
                    // Taps between rows land on the menu, not the scrim under it.
                    .pointerInput(Unit) {}
                    .clip(menuShape)
                    .background(plate)
                    .border(0.5.dp, hairline, menuShape),
            ) {
                actions(menuItem)
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val margin = 12.dp.roundToPx()
        val gap = 10.dp.roundToPx()
        val pad = platePadding.roundToPx()
        val top = insets.getTop(this) + 8.dp.roundToPx()
        val bottom = height - insets.getBottom(this) - 8.dp.roundToPx()

        val backdrop = measurables[0].measure(Constraints.fixed(width, height))

        // The held item, in this layout's own coordinates. The pop never uses
        // clipped screen bounds for size. It uses the cover's own real size;
        // the laid-out bounds only set where the pop starts.
        val itemBounds = (coverRect ?: heldItem.bounds).translate(-overlayOffset)
        // The popped cover stays at its real size, at 1x, then pops up to
        // POP_SCALE. It never shrinks. The name line under it gets a wide
        // width of its own, so most names fit still in one line. Only a
        // name longer than that wide line scrolls (basicMarquee above,
        // which does nothing when the text fits).
        val hasTitle = !heldItem.title.isNullOrBlank()
        val hasSubtitle = !heldItem.subtitle.isNullOrBlank()
        val titleHeightPx = when {
            hasTitle && hasSubtitle -> 62.dp.roundToPx()
            hasTitle -> 38.dp.roundToPx()
            hasSubtitle -> 24.dp.roundToPx()
            else -> 0
        }
        val textW = if (hasTitle) {
            (width - margin * 2).coerceAtMost(340.dp.roundToPx())
        } else {
            naturalCoverPx
        }
        val naturalW = maxOf(naturalCoverPx, textW) + pad * 2
        val naturalH = naturalCoverPx + pad * 2 + titleHeightPx
        val fitScale = minOf(
            (width - margin * 2).toFloat() / naturalW.coerceAtLeast(1),
            (bottom - top).toFloat() / naturalH.coerceAtLeast(1),
        )
        val popScale = minOf(POP_SCALE, fitScale).coerceAtLeast(1f)
        val visualW = naturalW * popScale
        val visualH = naturalH * popScale
        val card = measurables[1].measure(Constraints.fixed(naturalW, naturalH))

        val menuWidth = (width - margin * 2).coerceAtMost(280.dp.roundToPx()).coerceAtLeast(0)
        val menuMaxHeight = (bottom - top - visualH.roundToInt() - gap).coerceAtLeast(0)
        val menu = measurables[2].measure(
            Constraints(minWidth = menuWidth, maxWidth = menuWidth, maxHeight = menuMaxHeight),
        )

        // Where the lifted cover rests: the exact screen centre, always. It
        // is never clamped toward the edge it was held at, so a corner item
        // travels the same distance and lands the same way as a centred one.
        // The menu hangs below it by preference, above it when there is no
        // room below, and the cover slides only as far as the menu needs.
        val visualCenterX = width / 2f
        var visualTop = ((top + bottom) / 2f) - visualH / 2f
        if (visualH <= (bottom - top).toFloat()) {
            visualTop = visualTop.coerceIn(top.toFloat(), bottom - visualH)
        }
        val menuBelow: Boolean
        when {
            visualTop + visualH + gap + menu.height <= bottom -> menuBelow = true
            visualTop - gap - menu.height >= top -> menuBelow = false
            else -> {
                menuBelow = true
                visualTop = (bottom - menu.height - gap - visualH).coerceAtLeast(top.toFloat())
            }
        }
        val visualLeft = visualCenterX - visualW / 2f
        val visualCenterY = visualTop + visualH / 2f

        // The menu centres under the cover, kept on screen by the margins.
        val alignEnd = false
        val menuX = (visualCenterX - menuWidth / 2f).roundToInt()
            .coerceIn(margin, (width - margin - menuWidth).coerceAtLeast(margin))
        val menuY = if (menuBelow) {
            (visualTop + visualH + gap).roundToInt()
        } else {
            (visualTop - gap - menu.height).roundToInt()
        }

        // The card is placed at its natural size and scaled about its centre,
        // so its centre is where the visual rectangle's is.
        val cardX = (visualCenterX - naturalW / 2f).roundToInt()
        val cardY = (visualCenterY - naturalH / 2f).roundToInt()
        // How far the card travels back to sit over the cover it copies. At
        // rest the picture is unscaled, so it lands exactly on the cover.
        val fromDx = itemBounds.center.x - visualCenterX
        val fromDy = itemBounds.center.y - visualCenterY

        layout(width, height) {
            backdrop.place(0, 0)
            card.placeWithLayer(cardX, cardY) {
                val p = progress.value
                if (reduceMotion) {
                    alpha = p.coerceIn(0f, 1f)
                } else {
                    val scale = lerp(1f, popScale, p)
                    scaleX = scale
                    scaleY = scale
                    translationX = lerp(fromDx, 0f, p)
                    translationY = lerp(fromDy, 0f, p)
                    alpha = (p * 3f).coerceIn(0f, 1f)
                }
            }
            menu.placeWithLayer(menuX, menuY) {
                val p = progress.value
                alpha = ((p - 0.1f) / 0.9f).coerceIn(0f, 1f)
                if (!reduceMotion) {
                    // Grows out of the corner nearest the item, and travels
                    // with it.
                    transformOrigin = TransformOrigin(
                        pivotFractionX = if (alignEnd) 1f else 0f,
                        pivotFractionY = if (menuBelow) 0f else 1f,
                    )
                    val scale = lerp(0.55f, 1f, p)
                    scaleX = scale
                    scaleY = scale
                    translationX = lerp(fromDx, 0f, p)
                    translationY = lerp(fromDy, 0f, p)
                }
            }
        }
    }
}

private suspend fun PointerInputScope.swallowAll() {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}
