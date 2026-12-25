package com.allniteco.nitelm.ui

import androidx.compose.ui.graphics.Color

/**
 * NiteLM's colour, chosen in Settings → Appearance. [glow] and [deep] are the lit and shaded sides of Live's smoke;
 * [light] and [dark] are the accent of buttons, switches and sliders on light and dark screens.
 */
internal enum class Tint(glow: Long, deep: Long, light: Long, dark: Long) {
    Tide(0xFF4E8CFF, 0xFF12348C, 0xFF2F5FE0, 0xFF9DBBFF),
    Aurora(0xFF34C796, 0xFF084E42, 0xFF0B7558, 0xFF7BE5BF),
    Dusk(0xFFFF805C, 0xFF802622, 0xFFBF3A22, 0xFFFFA88F),
    Orchid(0xFFB684FF, 0xFF4C268C, 0xFF863DCB, 0xFFD8AEFF),
    Graphite(0xFFC4CCDA, 0xFF3A404E, 0xFF0D0D0D, 0xFFFFFFFF);

    val glow = Color(glow)
    val deep = Color(deep)
    val light = Color(light)
    val dark = Color(dark)

    companion object {
        fun named(name: String?) = entries.firstOrNull { it.name == name } ?: Tide
    }
}
