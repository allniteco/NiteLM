package com.allniteco.nitelm.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

// Adapted from RapidMRT's FrostedSurfaces.kt. The bottom edge mirrors the top mask.
private val TopEdgeMask = Brush.verticalGradient(
    0f to Color.Black,
    .2f to Color.Black.copy(alpha = .90f),
    .4f to Color.Black.copy(alpha = .65f),
    .6f to Color.Black.copy(alpha = .35f),
    .8f to Color.Black.copy(alpha = .10f),
    1f to Color.Transparent,
)

private val BottomEdgeMask = Brush.verticalGradient(
    0f to Color.Transparent,
    .2f to Color.Black.copy(alpha = .10f),
    .4f to Color.Black.copy(alpha = .35f),
    .6f to Color.Black.copy(alpha = .65f),
    .8f to Color.Black.copy(alpha = .90f),
    1f to Color.Black,
)

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun FrostedViewport(
    modifier: Modifier,
    tint: Color,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!enabled) {
        Box(modifier, content = content)
        return
    }
    val haze = remember { HazeState() }
    Box(modifier) {
        Box(Modifier.fillMaxSize().hazeSource(haze).background(tint), content = content)
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(16.dp)
            .edgeGlass(haze, tint))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(16.dp)
            .edgeGlass(haze, tint, BottomEdgeMask))
    }
}

@OptIn(ExperimentalHazeApi::class)
private fun Modifier.edgeGlass(state: HazeState, tint: Color, edgeMask: Brush = TopEdgeMask): Modifier = hazeEffect(state) {
    blurRadius = 6.dp
    tints = listOf(HazeTint(tint.copy(alpha = .46f)))
    noiseFactor = 0f
    mask = edgeMask
}
