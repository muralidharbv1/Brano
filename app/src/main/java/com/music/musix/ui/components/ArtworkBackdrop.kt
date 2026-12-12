package com.music.musix.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.music.musix.ui.theme.ArtworkPalette

/**
 * The flat near-black fill a sheet sits on, in place of the old artwork wash.
 *
 * The artwork colours are no longer tinted into any surface; the sheet keeps
 * its own solid panel colour and its hairline instead.
 */
@Composable
fun ArtworkBackdrop(
    @Suppress("UNUSED_PARAMETER") palette: ArtworkPalette,
    @Suppress("UNUSED_PARAMETER") imageUrl: String? = null,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") washFraction: Float = 0.72f,
    @Suppress("UNUSED_PARAMETER") artPx: Int = 0,
) {
    Box(modifier.fillMaxSize().background(Color.Black))
}
