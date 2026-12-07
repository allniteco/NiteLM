package com.allniteco.nitelm.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Ring, gap and label of the pull indicator. */
private val IndicatorHeight = 76.dp

/**
 * Reference: pulling up past the end of a conversation lifts it and fills a ring labelled "New chat"; once full,
 * the ring becomes a filled new-chat button with a tick of haptics, and letting go there starts a new chat.
 */
@Composable
internal fun BoxScope.PullToNewChat(
    enabled: Boolean,
    reducedMotion: Boolean,
    bottom: () -> Int,
    onNewChat: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val threshold = with(density) { 120.dp.toPx() }
    var pull by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val trigger by rememberUpdatedState(onNewChat)
    val armed by remember { derivedStateOf { pull >= threshold } }
    val connection = remember(enabled, threshold) {
        object : NestedScrollConnection {
            fun drag(by: Float) {
                val wasArmed = pull >= threshold
                pull = (pull + by).coerceAtLeast(0f)
                if (!wasArmed && pull >= threshold) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            }
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Dragging back down first lowers the pull before the list scrolls again.
                if (pull <= 0f || available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                val used = minOf(available.y, pull * 2)
                drag(-used / 2)
                return Offset(0f, used)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!enabled || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                drag(-available.y / 2)
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull <= 0f) return Velocity.Zero
                if (pull >= threshold) trigger()
                if (reducedMotion) pull = 0f
                else scope.launch { animate(pull, 0f, animationSpec = spring(stiffness = 600f)) { value, _ -> pull = value } }
                return available
            }
        }
    }
    content(Modifier.nestedScroll(connection).graphicsLayer { translationY = -pull })
    if (pull > 0f) {
        val colors = MaterialTheme.colorScheme
        val pop by animateFloatAsState(if (armed) 1f else 0f, spring(.5f, 700f), label = "new chat pop")
        Column(
            Modifier.align(Alignment.BottomCenter).height(IndicatorHeight).clearAndSetSemantics { }.graphicsLayer {
                val progress = (pull / threshold).coerceIn(0f, 1f)
                // Reference: the ring lives in the space the lifted conversation opens above the composer, centred
                // there and never larger than that space, so it never covers the last message or its actions.
                val height = IndicatorHeight.toPx()
                val fit = (pull / height).coerceIn(0f, 1f)
                alpha = (progress * 3f).coerceAtMost(1f) * fit
                scaleX = .6f + .4f * fit; scaleY = scaleX
                translationY = -bottom() - pull / 2f + height / 2f
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(44.dp).graphicsLayer { scaleX = .8f + .2f * pop; scaleY = scaleX }) {
                    val stroke = 3.dp.toPx()
                    if (pop > 0f) drawCircle(colors.primary.copy(alpha = pop), size.minDimension / 2)
                    val inset = stroke / 2
                    val ring = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                    drawArc(colors.primary.copy(alpha = .25f), 0f, 360f, false, Offset(inset, inset), ring, style = Stroke(stroke))
                    drawArc(colors.primary, -90f, 360f * (pull / threshold).coerceIn(0f, 1f), false, Offset(inset, inset), ring,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
                if (pop > 0f) Icon(NiteIcons.Edit, null, Modifier.size(20.dp).graphicsLayer { alpha = pop }, tint = colors.onPrimary)
            }
            Text("New chat", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
