package com.allniteco.nitelm.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.InferenceMetrics
import com.allniteco.nitelm.core.RuntimeState
import java.util.Locale

/** One measured stage of producing an answer. Times come from the app's own clock as the engine reports each phase. */
internal class TraceStep(val state: RuntimeState, val round: Int, val start: Long) {
    var end by mutableStateOf<Long?>(null)
}

/**
 * What NiteLM actually did for one answer, in order, with real durations: no invented steps. A long answer that
 * fills its output limit shows each extra round as "Continuing the answer".
 */
@Stable
internal class Trace(val messageId: String) {
    val steps = mutableStateListOf<TraceStep>()
    val rounds = mutableStateListOf<InferenceMetrics>()
    val start = SystemClock.elapsedRealtime()
    var end by mutableStateOf<Long?>(null)
    var outcome by mutableStateOf<RuntimeState?>(null)

    fun phase(state: RuntimeState) {
        if (state !in Tracked || steps.lastOrNull()?.state == state) return
        val now = SystemClock.elapsedRealtime()
        steps.lastOrNull()?.let { if (it.end == null) it.end = now }
        val round = steps.count { it.state == RuntimeState.Preparing } + if (state == RuntimeState.Preparing) 1 else 0
        steps += TraceStep(state, round.coerceAtLeast(1), now)
        end = null
        outcome = null
    }

    fun finish(result: RuntimeState) {
        val now = SystemClock.elapsedRealtime()
        steps.lastOrNull()?.let { if (it.end == null) it.end = now }
        end = now
        outcome = result
    }

    private companion object {
        val Tracked = setOf(RuntimeState.Preparing, RuntimeState.Evaluating, RuntimeState.Generating)
    }
}

/**
 * Reference (AnythingLLM's run view), made NiteLM's own: a header with the bot and the live stage in a soft shimmer,
 * over a timeline of the stages so far with their measured times. Once the answer is done it folds into one line that
 * opens again on tap.
 */
@Composable
internal fun ThinkingPanel(trace: Trace, live: Boolean, reducedMotion: Boolean) {
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable(trace.messageId, live) { mutableStateOf(live) }
    val active = trace.steps.lastOrNull()
    val headline = when {
        live -> active?.let { label(it) } ?: "Getting ready"
        trace.outcome == RuntimeState.Cancelled -> "Stopped after ${duration(trace.start, trace.end)}"
        trace.outcome != null && trace.outcome != RuntimeState.Completed -> "Stopped: ${trace.outcome!!.label}"
        else -> "Answered in ${duration(trace.start, trace.end)}"
    }
    Column(
        Modifier.animateContentSize().semantics(mergeDescendants = true) {
            stateDescription = if (open) "Details shown" else "Details hidden"
        },
    ) {
        Row(
            Modifier.clickable(role = Role.Button, onClickLabel = if (open) "Hide details" else "Show details") { open = !open }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PeekBot(
                Modifier.size(22.dp, 20.dp),
                when {
                    !live -> BotActivity.Idle
                    active?.state == RuntimeState.Generating -> BotActivity.Generating
                    else -> BotActivity.Processing
                },
                reducedMotion, interactive = false,
            )
            val style = MaterialTheme.typography.bodyMedium
            if (live && !reducedMotion) Shimmer(headline, style, colors.onSurfaceVariant)
            else Text(headline, style = style, color = colors.onSurfaceVariant)
            Icon(NiteIcons.ExpandMore, null, Modifier.size(18.dp).rotate(if (open) 180f else 0f), tint = colors.onSurfaceVariant)
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.padding(start = 6.dp, top = 4.dp)) {
                trace.steps.forEachIndexed { index, step ->
                    val last = index == trace.steps.lastIndex
                    val running = live && last && step.end == null
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        // The rail and its dot; the running stage's dot is brighter.
                        Box(Modifier.width(12.dp).fillMaxHeight().drawBehind {
                            val x = size.width / 2
                            val dotY = 10.dp.toPx()
                            if (!last) drawLine(colors.outlineVariant, Offset(x, dotY), Offset(x, size.height + 2.dp.toPx()), 1.dp.toPx())
                            drawCircle(if (running) colors.onSurface else colors.onSurfaceVariant.copy(alpha = .6f), 3.dp.toPx(), Offset(x, dotY))
                        })
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.padding(bottom = if (last) 0.dp else 12.dp)) {
                            Text(label(step), style = MaterialTheme.typography.bodyMedium,
                                color = if (running) colors.onSurface else colors.onSurfaceVariant)
                            val detail = detail(trace, step)
                            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant.copy(alpha = .8f))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private fun label(step: TraceStep) = when (step.state) {
    RuntimeState.Preparing -> if (step.round > 1) "Continuing the answer" else "Preparing context"
    RuntimeState.Evaluating -> "Reading your prompt"
    else -> "Writing the answer"
}

private fun detail(trace: Trace, step: TraceStep): String? {
    val end = step.end ?: return null
    val time = duration(step.start, end)
    val metrics = trace.rounds.getOrNull(step.round - 1)
    return when {
        metrics == null -> time
        step.state == RuntimeState.Evaluating -> "$time · ${metrics.promptTokens} tokens"
        step.state == RuntimeState.Generating -> {
            val writing = (metrics.totalMs - metrics.evaluationMs).coerceAtLeast(1)
            "$time · ${metrics.generatedTokens} tokens · ${String.format(Locale.getDefault(), "%.1f", metrics.generatedTokens * 1000f / writing)} tokens/s"
        }
        else -> time
    }
}

private fun duration(start: Long, end: Long?): String {
    val ms = ((end ?: SystemClock.elapsedRealtime()) - start).coerceAtLeast(0)
    return if (ms < 1000) "${ms}ms" else String.format(Locale.getDefault(), "%.1fs", ms / 1000f)
}

/** Text with a soft highlight sweeping across it, for the stage that is still running. */
@Composable
private fun Shimmer(text: String, style: TextStyle, color: Color) {
    val sweep by rememberInfiniteTransition(label = "shimmer")
        .animateFloat(-300f, 900f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    Text(text, style = style.copy(brush = Brush.linearGradient(
        listOf(color.copy(alpha = .45f), color, color.copy(alpha = .45f)),
        start = Offset(sweep - 150f, 0f), end = Offset(sweep + 150f, 0f),
    )))
}

/** Keeps [trace] in step with the engine's reported phase and metrics while an answer is being produced. */
@Composable
internal fun TrackTrace(trace: Trace?, generating: Boolean, runtime: RuntimeState, metrics: InferenceMetrics?) {
    LaunchedEffect(trace, generating, runtime) {
        val t = trace ?: return@LaunchedEffect
        if (generating) t.phase(runtime) else if (t.end == null && t.steps.isNotEmpty()) t.finish(runtime)
    }
    LaunchedEffect(trace, metrics) {
        if (trace != null && metrics != null && trace.rounds.lastOrNull() !== metrics) trace.rounds += metrics
    }
}
