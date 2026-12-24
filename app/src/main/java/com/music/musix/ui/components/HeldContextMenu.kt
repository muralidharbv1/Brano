package com.music.musix.ui.components

import android.provider.Settings
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/** How much larger than itself a held item pops when it lifts — see the layout below. */
private const val POP_SCALE = 1.12f

/**
 * The menu a *held* item lifts into, in the shape Apple Music uses: the item
 * itself pops out from the exact cover pressed, and returns cleanly back to
 * its original spot on dismiss or swipe-back (including small live swipes).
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

    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissDragThresholdPx = with(density) { 40.dp.toPx() }
    val fullDragPx = with(density) { 260.dp.toPx() }

    LaunchedEffect(open) {
        if (open) {
            progress.animateTo(
                1f,
                if (reduceMotion) {
                    tween(durationMillis = 120, easing = LinearEasing)
                } else {
                    spring(dampingRatio = 0.78f, stiffness = 460f)
                },
            )
        } else {
            progress.animateTo(
                0f,
                tween(durationMillis = if (reduceMotion) 100 else 220, easing = FastOutSlowInEasing),
            )
            last = null
        }
    }

    PredictiveBackHandler(enabled = open) { backEvents ->
        try {
            backEvents.collect { event ->
                if (!reduceMotion) {
                    progress.snapTo((1f - event.progress * 0.85f).coerceIn(0.15f, 1f))
                }
            }
            onDismiss()
        } catch (_: CancellationException) {
            if (!reduceMotion) {
                progress.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 480f))
            }
        }
    }

    val coverRect = heldItem.coverBounds
    val popCoverDp = 216.dp
    val naturalCoverPx = with(density) { popCoverDp.roundToPx() }.coerceAtLeast(1)
    val coverOnly = heldItem.coverUrl != null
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

    val dragToDismiss = Modifier.pointerInput(open, reduceMotion) {
        if (!open) return@pointerInput
        var total = Offset.Zero
        detectDragGestures(
            onDragStart = { total = Offset.Zero },
            onDrag = { change, dragAmount ->
                change.consume()
                total += dragAmount
                if (!reduceMotion) {
                    val dist = hypot(total.x, total.y)
                    val next = (1f - (dist / fullDragPx)).coerceIn(0.25f, 1f)
                    scope.launch { progress.snapTo(next) }
                }
            },
            onDragEnd = {
                if (hypot(total.x, total.y) >= dismissDragThresholdPx) {
                    onDismiss()
                } else if (!reduceMotion) {
                    scope.launch { progress.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 480f)) }
                }
            },
            onDragCancel = {
                if (!reduceMotion) {
                    scope.launch { progress.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 480f)) }
                }
            },
        )
    }

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOffset = it.positionInWindow() }
            .then(if (open) Modifier else Modifier.pointerInput(Unit) { swallowAll() }),
        content = {
            val backdropAlpha = { progress.value.coerceIn(0f, 1f) }
            Spacer(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropAlpha() }
                    .background(scrimColor)
                    .then(dragToDismiss)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = open,
                        onClick = onDismiss,
                    ),
            )
            Box(
                Modifier
                    .then(if (reduceMotion || coverOnly) Modifier else Modifier.shadow(20.dp, cardShape, clip = false))
                    .then(dragToDismiss)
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
                val coverDp = with(density) { naturalCoverPx.toDp() }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (heldItem.coverUrl != null) {
                        val request = remember(heldItem.coverUrl) {
                            ImageRequest.Builder(context)
                                .data(heldItem.coverUrl)
                                .size(720)
                                .crossfade(false)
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = ((progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f) }
                                .basicMarquee(),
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = ((progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                        )
                    }
                }
            }
            Column(
                Modifier
                    .then(dragToDismiss)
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

        val itemBounds = (coverRect ?: heldItem.bounds).translate(-overlayOffset)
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
        val visualCenterY = visualTop + visualH / 2f

        val menuX = (visualCenterX - menuWidth / 2f).roundToInt()
            .coerceIn(margin, (width - margin - menuWidth).coerceAtLeast(margin))
        val menuY = if (menuBelow) {
            (visualTop + visualH + gap).roundToInt()
        } else {
            (visualTop - gap - menu.height).roundToInt()
        }

        val cardX = (visualCenterX - naturalW / 2f).roundToInt()
        val cardY = (visualCenterY - naturalH / 2f).roundToInt()

        // Match the pressed cover's exact size & center at progress = 0f.
        val sourceSizePx = minOf(itemBounds.width, itemBounds.height).coerceAtLeast(1f)
        val fromScale = (sourceSizePx / naturalCoverPx.toFloat()).coerceIn(0.20f, 1.5f)
        val fromDx = itemBounds.center.x - visualCenterX
        val fromDy = itemBounds.center.y - visualCenterY + (titleHeightPx / 2f) * fromScale

        layout(width, height) {
            backdrop.place(0, 0)
            card.placeWithLayer(cardX, cardY) {
                val p = progress.value
                if (reduceMotion) {
                    alpha = p.coerceIn(0f, 1f)
                } else {
                    val scale = lerp(fromScale, popScale, p)
                    scaleX = scale
                    scaleY = scale
                    translationX = lerp(fromDx, 0f, p)
                    translationY = lerp(fromDy, 0f, p)
                    alpha = (p * 4f).coerceIn(0f, 1f)
                }
            }
            menu.placeWithLayer(menuX, menuY) {
                val p = progress.value
                alpha = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
                if (!reduceMotion) {
                    transformOrigin = TransformOrigin(
                        pivotFractionX = 0.5f,
                        pivotFractionY = if (menuBelow) 0f else 1f,
                    )
                    val scale = lerp(0.75f, 1f, p)
                    scaleX = scale
                    scaleY = scale
                    translationX = lerp(fromDx * 0.6f, 0f, p)
                    translationY = lerp(fromDy * 0.6f, 0f, p)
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
