package com.allniteco.nitelm.ui

import android.app.ActivityManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.Destination
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

private val tabs = listOf(
    Triple(Destination.Chat, "Home", Icons.Rounded.Home),
    Triple(Destination.History, "History", Icons.Rounded.History),
    Triple(Destination.Models, "Models", Icons.Rounded.Layers),
    Triple(Destination.Intelligence, "Modes", Icons.Rounded.Tune),
    Triple(Destination.Settings, "Settings", Icons.Rounded.Settings),
)

internal fun Destination.isPrimaryTab() = tabs.any { it.first == this }

@Composable
internal fun canFrostChrome(): Boolean {
    val context = LocalContext.current
    val power = context.getSystemService(PowerManager::class.java)
    val memory = context.getSystemService(ActivityManager::class.java)
    return Build.VERSION.SDK_INT >= 31 && !power.isPowerSaveMode && !memory.isLowRamDevice &&
        power.currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE
}

@Composable
internal fun GlassDock(selected: Destination, haze: HazeState, onSelect: (Destination) -> Unit) {
    val frost = canFrostChrome()
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .35f
    val base = colors.surface
    val glass = if (frost) Modifier.hazeEffect(haze) {
        blurRadius = 14.dp
        tints = listOf(HazeTint(base.copy(alpha = .72f)))
        noiseFactor = .03f
    } else Modifier.background(base)
    val highlight = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = if (dark) .06f else .60f), Color.Transparent,
            Color.White.copy(alpha = if (dark) .02f else .20f))
    )

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 11.dp)
            .height(62.dp).clip(CircleShape).then(glass).background(highlight)
            .border(.6.dp, colors.outlineVariant, CircleShape).padding(4.dp)
            .selectableGroup(),
    ) {
        val slotWidth = maxWidth / tabs.size
        val index = tabs.indexOfFirst { it.first == selected }.coerceAtLeast(0)
        val position by animateDpAsState(
            slotWidth * index,
            if (LocalReducedMotion.current) snap() else tween(230),
            label = "Selected tab",
        )
        Box(Modifier.offset(x = position).width(slotWidth).fillMaxHeight()
            .background(colors.primary.copy(alpha = if (dark) .22f else .12f), CircleShape))
        Row(Modifier.fillMaxSize()) {
            tabs.forEach { (destination, label, icon) ->
                val active = destination == selected
                val ink = if (active) colors.primary else colors.onSurface
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .clickable(role = Role.Tab) { onSelect(destination) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = label
                            this.selected = active
                        },
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, null, Modifier.size(22.dp), tint = ink)
                    Text(label, color = ink, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
