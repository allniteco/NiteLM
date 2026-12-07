package com.allniteco.nitelm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.LocalModel
import com.allniteco.nitelm.core.Mode
import com.allniteco.nitelm.core.UiState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The three answer styles, in the reference's order from quick to careful. */
internal enum class Effort(val label: String, val caption: String) {
    Fast("Fast", "Short answers with a small context. Lightest on battery."),
    Balanced("Balanced", "Answers straight away, within your inference limits."),
    Think("Think", "Reasons before answering. Slower, often better.");

    companion object {
        fun of(state: UiState) = when {
            state.preferences.mode == Mode.Lite -> Fast
            state.thinking -> Think
            else -> Balanced
        }
    }
}

/** "0.8B" from "Qwen3.5-0.8B", the part people tell models apart by; the whole name when there is none. */
internal fun shortModelName(name: String): String = Regex("""(\d+(?:\.\d+)?[BbMm])\b""").findAll(name).lastOrNull()?.value?.uppercase() ?: name

/** Reference: the model and its effort as one label, the model in bold ("6.2 High"). */
internal fun effortLabel(state: UiState): AnnotatedString = buildAnnotatedString {
    state.model?.let { withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(shortModelName(it.name)) }; append(" ") }
    append(Effort.of(state).label)
}

/**
 * Reference (ChatGPT's model switch), made NiteLM's own: the screen dims, the installed models sit in a segmented
 * pill at the top, and the composer becomes a large three-stop slider under the current choice. The keyboard stays.
 */
@Composable
internal fun ModelPicker(
    state: UiState,
    onEffort: (Effort) -> Unit,
    onModel: (LocalModel) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkAppearance.current
    val reduced = LocalReducedMotion.current
    val shown = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, spring(.9f, 900f)) }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) }
            .background(colors.background.copy(alpha = .94f))
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onDismiss),
    ) {
        if (state.models.isNotEmpty()) Row(
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(top = 12.dp)
                .widthIn(max = 520.dp).padding(horizontal = 24.dp)
                .clip(CircleShape).background(if (dark) Color(0xFF3A3A3C) else Color(0xFFE5E5EA))
                .horizontalScroll(rememberScrollState()).padding(4.dp),
        ) {
            state.models.forEach { model ->
                val active = model.sha256 == state.model?.sha256
                Text(
                    model.name,
                    Modifier.clip(CircleShape)
                        .background(if (active) (if (dark) Color(0xFF1C1C1E) else Color.White) else Color.Transparent)
                        .clickable(enabled = !active && !state.generating) { onModel(model) }
                        .semantics { selected = active; role = Role.Tab }
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (active) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).union(WindowInsets.safeDrawing))
                .padding(horizontal = 24.dp, vertical = 20.dp).widthIn(max = 520.dp)
                .graphicsLayer { translationY = (1f - shown.value) * 24.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val effort = Effort.of(state)
            Text(
                if (state.model == null) AnnotatedString(effort.label) else effortLabel(state),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Normal),
                color = colors.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(effort.caption, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            EffortSlider(effort, onEffort)
        }
    }
}

/** Each answer style's colour, from a calm green through Apple's blue to a deep violet for careful reasoning. */
private val EffortTint = listOf(Color(0xFF30D158), Color(0xFF0A84FF), Color(0xFF8E5CF7))

private fun tintAt(position: Float): Color {
    val i = position.toInt().coerceIn(0, EffortTint.size - 2)
    return lerp(EffortTint[i], EffortTint[i + 1], (position - i).coerceIn(0f, 1f))
}

/**
 * A large glass-like pill with three stops: the fill takes the colour of the style under the thumb, the white thumb
 * swells while held, and each stop clicks under the finger. Tapping, dragging and the labels below all choose a stop.
 */
@Composable
private fun EffortSlider(effort: Effort, onEffort: (Effort) -> Unit) {
    val dark = LocalDarkAppearance.current
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val stops = Effort.entries.size - 1
    val position = remember { Animatable(effort.ordinal.toFloat()) }
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // Gesture handlers outlive recompositions, so they read the current choice, never the one they started with.
    val current by rememberUpdatedState(effort)
    val choose by rememberUpdatedState(onEffort)
    LaunchedEffect(effort) { position.animateTo(effort.ordinal.toFloat(), spring(.78f, 520f)) }
    fun settle(to: Int) {
        val target = Effort.entries[to.coerceIn(0, stops)]
        scope.launch { position.animateTo(target.ordinal.toFloat(), spring(.78f, 520f)) }
        scope.launch { press.animateTo(0f, spring(.6f, 700f)) }
        if (target != current) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            choose(target)
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(76.dp)
                .shadow(if (dark) 0.dp else 10.dp, CircleShape, ambientColor = tintAt(position.value), spotColor = tintAt(position.value))
                .clip(CircleShape)
                .background(if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7))
                .border(1.dp, if (dark) Color.White.copy(alpha = .08f) else Color.Black.copy(alpha = .05f), CircleShape)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Answer style"
                    stateDescription = effort.label
                }
                // The track takes its own touches, so a tap on it never closes the picker underneath.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            val inset = 8.dp
            val thumb = 76.dp - inset * 2
            val travel = maxWidth - inset * 2 - thumb
            Box(
                Modifier.fillMaxSize().padding(inset)
                    .pointerInput(travel) {
                        val length = travel.toPx()
                        var at = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                at = position.value
                                scope.launch { press.animateTo(1f, spring(.6f, 700f)) }
                            },
                            onDragEnd = { settle(at.roundToInt()) },
                            onDragCancel = { settle(at.roundToInt()) },
                        ) { change, amount ->
                            change.consume()
                            val before = at.roundToInt()
                            at = (at + amount / length * stops).coerceIn(0f, stops.toFloat())
                            if (at.roundToInt() != before) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            scope.launch { position.snapTo(at) }
                        }
                    }
                    .pointerInput(travel) {
                        val length = travel.toPx()
                        detectTapGestures(
                            onPress = {
                                scope.launch { press.animateTo(1f, spring(.6f, 700f)) }
                                if (!tryAwaitRelease()) scope.launch { press.animateTo(0f, spring(.6f, 700f)) }
                            },
                        ) { settle(((it.x - size.height / 2f) / length * stops).roundToInt()) }
                    }
                    .drawBehind {
                        val h = size.height
                        val x = travel.toPx() * position.value / stops
                        val tint = tintAt(position.value)
                        // The fill runs from the start to under the thumb, lighter at its leading edge like lit glass.
                        drawRoundRect(
                            Brush.horizontalGradient(listOf(tint.copy(alpha = .85f), tint), startX = 0f, endX = x + h),
                            Offset.Zero, Size(x + h, h), CornerRadius(h / 2),
                        )
                        for (i in 0..stops) {
                            val cx = h / 2 + travel.toPx() * i / stops
                            val passed = i <= position.value + .01f
                            drawCircle((if (passed) Color.White else colors.onSurfaceVariant).copy(alpha = if (passed) .55f else .35f),
                                h * .09f, Offset(cx, h / 2))
                        }
                    },
            ) {
                Box(
                    Modifier.offset { IntOffset((travel.toPx() * position.value / stops).roundToInt(), 0) }
                        .size(thumb)
                        .graphicsLayer { val s = 1f + .08f * press.value; scaleX = s; scaleY = s }
                        .shadow(6.dp, CircleShape)
                        .background(Color.White, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        // The stops, named under the track; each is its own accessible choice.
        Row(Modifier.fillMaxWidth()) {
            Effort.entries.forEach { e ->
                val chosen = e == effort
                Text(
                    e.label,
                    Modifier.weight(1f).clip(CircleShape)
                        .clickable(role = Role.RadioButton) { settle(e.ordinal) }
                        .semantics { selected = chosen }
                        .padding(vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (chosen) colors.onSurface else colors.onSurfaceVariant,
                    textAlign = when (e.ordinal) { 0 -> TextAlign.Start; stops -> TextAlign.End; else -> TextAlign.Center },
                )
            }
        }
    }
}