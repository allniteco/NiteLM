package com.allniteco.nitelm.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Where the opening animation's bot sits when it ends: its body's centre in window pixels. */
class LaunchArrival(val center: Offset, val shown: () -> Unit)

/**
 * Carries the opening animation's bot over to the Home screen bot. While [awaiting], Home's bot stays hidden under
 * the opening screen; once [arrival] is set it draws itself exactly over the opening bot, calls [LaunchArrival.shown]
 * (which removes the opening screen), waits while the [title] is written under it and glides into its place.
 */
@Stable
class LaunchHandoff {
    var awaiting by mutableStateOf(false)
    var arrival by mutableStateOf<LaunchArrival?>(null)
    /** How far the bot has glided home, 0 to 1: the rest of Home fades in with it, so nothing shows under the bot. */
    var settle by mutableFloatStateOf(1f)
    /** Top centre of the title under the bot, in window pixels, while it is on screen (see LaunchTitle). */
    var title by mutableStateOf<Offset?>(null)
    /** How much of the title is typed, 0 to 1; the bot's eyes read along. */
    var typed by mutableFloatStateOf(0f)
    /** True once the title falls apart: the bot smiles at it. */
    var leaving by mutableStateOf(false)
}

val LocalLaunchHandoff = staticCompositionLocalOf<LaunchHandoff?> { null }

/**
 * Fades and lifts Home's text and controls in during the second half of the bot's glide, so they are never drawn
 * under it, and the opening screen, the bot and Home move as one. Does nothing once the app has launched.
 */
@Composable
internal fun Modifier.launchReveal(): Modifier {
    val handoff = LocalLaunchHandoff.current ?: return this
    val lift = with(LocalDensity.current) { 12.dp.toPx() }
    return graphicsLayer {
        val p = ((handoff.settle - .4f) / .6f).coerceIn(0f, 1f)
        alpha = p
        translationY = (1f - p) * lift
    }
}