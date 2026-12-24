package com.music.musix.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.musix.data.settings.AppSettings

/**
 * The uniform glass used by ordinary top bars.
 *
 * It occupies only the status-bar inset and the 52dp bar itself. Its material
 * is deliberately identical to [FloatingBottomBar]'s non-liquid-glass surface:
 * the same regular Haze material, the same surface colour and the same
 * reduced-resolution sampling supplied by [optimizedHazeEffect].
 * [FrostedTopBar] draws the hairline at its lower edge.
 *
 * Replay and artwork detail pages draw neither component and let their own
 * full-bleed background show through unchanged.
 */
@Composable
fun TopBarBlur(
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    // FrostedTopBar supplies the solid surface when dynamic blur is reduced.
    if (reduceDynamicBlur) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(topBarHeight())
            .background(MaterialTheme.colorScheme.background),
    )
}
