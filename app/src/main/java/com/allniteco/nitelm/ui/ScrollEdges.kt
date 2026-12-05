package com.allniteco.nitelm.ui

import android.app.ActivityManager
import android.os.Build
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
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

@Composable
internal fun rememberBackdropBlur(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Build.VERSION.SDK_INT >= 31 &&
            context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == false
    }
}

private fun Modifier.edgeFade(tint: Color, fromTop: Boolean): Modifier {
    val colors = listOf(tint, tint.copy(alpha = .7f), tint.copy(alpha = 0f))
    return background(Brush.verticalGradient(if (fromTop) colors else colors.reversed()))
}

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
    val canBlur = rememberBackdropBlur()
    val haze = remember { HazeState() }
    Box(modifier) {
        Box(Modifier.fillMaxSize()
            .then(if (canBlur) Modifier.hazeSource(haze) else Modifier)
            .background(tint), content = content)
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(8.dp)
            .then(if (canBlur) Modifier.edgeGlass(haze, tint) else Modifier.edgeFade(tint, fromTop = true)))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(8.dp)
            .then(if (canBlur) Modifier.edgeGlass(haze, tint, BottomEdgeMask) else Modifier.edgeFade(tint, fromTop = false)))
    }
}

@OptIn(ExperimentalHazeApi::class)
private fun Modifier.edgeGlass(state: HazeState, tint: Color, edgeMask: Brush = TopEdgeMask): Modifier = hazeEffect(state) {
    blurRadius = 6.dp
    tints = listOf(HazeTint(tint.copy(alpha = .46f)))
    noiseFactor = 0f
    mask = edgeMask
}

@OptIn(ExperimentalHazeApi::class)
internal fun Modifier.frostedComposer(state: HazeState, tint: Color, backdropColor: Color): Modifier = hazeEffect(state) {
    backgroundColor = backdropColor
    blurRadius = 16.dp
    inputScale = HazeInputScale.Auto
    tints = listOf(HazeTint(tint.copy(alpha = .84f)))
    noiseFactor = 0f
}

@OptIn(ExperimentalHazeApi::class)
internal fun Modifier.frostedDrawer(state: HazeState, tint: Color, backdropColor: Color): Modifier = hazeEffect(state) {
    backgroundColor = backdropColor
    blurRadius = 32.dp
    inputScale = HazeInputScale.Fixed(.5f)
    tints = listOf(HazeTint(tint.copy(alpha = .57f)))
    noiseFactor = 0f
}

@OptIn(ExperimentalHazeApi::class)
internal fun Modifier.frostedTop(state: HazeState, background: Color, canBlur: Boolean): Modifier {
    if (!canBlur) return edgeFade(background, fromTop = true)
    return hazeEffect(state) {
        inputScale = HazeInputScale.Fixed(.5f)
        blurRadius = 12.dp
        tints = listOf(HazeTint(background.copy(alpha = .55f)))
        noiseFactor = 0f
        progressive = HazeProgressive.verticalGradient(
            startIntensity = 1f,
            endIntensity = 0f,
            preferPerformance = true,
        )
        mask = Brush.verticalGradient(
            0f to Color.Black,
            .35f to Color.Black.copy(alpha = .94f),
            .72f to Color.Black.copy(alpha = .32f),
            1f to Color.Transparent,
        )
    }
}
