package com.allniteco.nitelm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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

/** Apple's system blue, as the reference fills its track with its own accent. */
private val SystemBlue = Color(0xFF0A84FF)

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
    LaunchedEffect(Unit) { shown.animateTo(1f, spring(.9f, 500f)) }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) }
            .background(colors.background.copy(alpha = .86f))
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
            Text(effort.caption, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            EffortSlider(effort, onEffort)
        }
    }
}

@Composable
private fun EffortSlider(effort: Effort, onEffort: (Effort) -> Unit) {
    val dark = LocalDarkAppearance.current
    val stops = Effort.entries.size - 1
    val position = remember { Animatable(effort.ordinal.toFloat()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(effort) { position.animateTo(effort.ordinal.toFloat(), spring(.82f, 600f)) }
    fun settle(to: Int) {
        val target = Effort.entries[to.coerceIn(0, stops)]
        scope.launch { position.animateTo(target.ordinal.toFloat(), spring(.82f, 600f)) }
        if (target != effort) onEffort(target)
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(96.dp).clip(CircleShape)
            .background(if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA))
            .semantics {
                contentDescription = "Answer style"
                stateDescription = effort.label
            }
            // The track takes its own touches, so a tap on it never closes the picker underneath.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val inset = 14.dp
        val thumb = 96.dp - inset * 2
        val travel = maxWidth - inset * 2 - thumb
        Box(
            Modifier.fillMaxSize().padding(inset)
                .pointerInput(travel) {
                    val length = travel.toPx()
                    var at = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { at = position.value },
                        onDragEnd = { settle(at.roundToInt()) },
                        onDragCancel = { settle(at.roundToInt()) },
                    ) { change, amount ->
                        change.consume()
                        at = (at + amount / length * stops).coerceIn(0f, stops.toFloat())
                        scope.launch { position.snapTo(at) }
                    }
                }
                .pointerInput(travel) {
                    val length = travel.toPx()
                    detectTapGestures { settle(((it.x - size.height / 2f) / length * stops).roundToInt()) }
                }
                .drawBehind {
                    val h = size.height
                    val x = travel.toPx() * position.value / stops
                    // The filled part of the track runs from the start to the thumb, as in the reference.
                    drawRoundRect(SystemBlue, Offset.Zero, Size(x + h, h), CornerRadius(h / 2))
                    for (i in 0..stops) {
                        val cx = h / 2 + travel.toPx() * i / stops
                        drawCircle((if (i <= position.value + .01f) Color.White else Color.Gray).copy(alpha = .35f), h * .13f, Offset(cx, h / 2))
                    }
                },
        ) {
            Box(
                Modifier.offset { IntOffset((travel.toPx() * position.value / stops).roundToInt(), 0) }
                    .size(thumb).clip(CircleShape).background(Color.White),
            )
        }
        // One accessibility target per stop; semantics only, so touches still reach the track.
        Row(Modifier.fillMaxSize()) {
            Effort.entries.forEach { e ->
                Box(Modifier.weight(1f).fillMaxSize().semantics {
                    role = Role.RadioButton
                    selected = e == effort
                    contentDescription = e.label
                    onClick { settle(e.ordinal); true }
                })
            }
        }
    }
}