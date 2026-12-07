package com.allniteco.nitelm.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset

/** Where the opening animation's bot sits when it ends: its body's centre in window pixels and its body width. */
class LaunchArrival(val center: Offset, val width: Float, val shown: () -> Unit)

/**
 * Carries the opening animation's bot over to the Home screen bot. While [awaiting], Home's bot stays hidden under
 * the opening screen; once [arrival] is set it draws itself exactly over the opening bot, calls [LaunchArrival.shown]
 * (which removes the opening screen) and glides into its place.
 */
@Stable
class LaunchHandoff {
    var awaiting by mutableStateOf(false)
    var arrival by mutableStateOf<LaunchArrival?>(null)
}

val LocalLaunchHandoff = staticCompositionLocalOf<LaunchHandoff?> { null }
