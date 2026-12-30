package com.allniteco.nitelm.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.RuntimeState
import com.allniteco.nitelm.core.Stage
import com.allniteco.nitelm.core.Trace
import com.allniteco.nitelm.core.TraceStep
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Reference (AnythingLLM's run view and ChatGPT's reasoning), made NiteLM's own: the bot beside the live stage and a
 * running clock; while the model reasons, its actual thoughts stream in a soft window. Once it starts writing the
 * panel folds away under "Thought for 6.2s" (or "Answered in 2.1s"), and opens on tap to the full timeline with real
 * durations, token counts and speed. Nothing here is invented: every line comes from the engine.
 */
@Composable
internal fun ThinkingPanel(trace: Trace, live: Boolean, reducedMotion: Boolean) {
    val colors = MaterialTheme.colorScheme
    var choice by rememberSaveable(trace.messageId) { mutableStateOf<Boolean?>(null) }
    val active = trace.steps.lastOrNull()
    // Open on its own while the model reasons; folds once the answer is being written, unless the person chose.
    val open = choice ?: (live && active?.stage != Stage.Writing)
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(live) {
        while (live) { now = SystemClock.elapsedRealtime(); delay(100) }
        now = SystemClock.elapsedRealtime()
    }
    val thinking = trace.thinkingMs(now)
    val headline = when {
        live -> when (active?.stage) {
            Stage.Thinking -> "Thinking"
            Stage.Writing -> "Writing"
            Stage.Reading -> if (trace.file) "Reading your file" else "Reading your prompt"
            Stage.Searching -> "Searching the web"
            else -> "Getting ready"
        } + " · " + seconds(now - trace.start)
        trace.outcome == RuntimeState.Cancelled -> "Stopped after ${duration(trace.start, trace.end)}"
        trace.outcome != null && trace.outcome != RuntimeState.Completed -> "Stopped: ${trace.outcome!!.label}"
        thinking != null && trace.thought.isNotEmpty() -> "Thought for ${format(thinking)}"
        else -> "Answered in ${duration(trace.start, trace.end)}"
    }
    Column(
        Modifier.semantics(mergeDescendants = true) {
            stateDescription = if (open) "Details shown" else "Details hidden"
        },
    ) {
        Row(
            // A pill-shaped press highlight, pulled out by its padding so the bot stays in line with the answer.
            Modifier.offset(x = (-8).dp).clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = if (open) "Hide details" else "Show details") { choice = !open }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PeekBot(
                Modifier.size(22.dp, 20.dp),
                when {
                    !live -> BotActivity.Idle
                    active?.stage == Stage.Writing -> BotActivity.Generating
                    else -> BotActivity.Processing
                },
                reducedMotion, interactive = false,
            )
            val style = MaterialTheme.typography.bodyMedium
            if (live && !reducedMotion) Shimmer(headline, style, colors.onSurfaceVariant)
            else Text(headline, style = style, color = colors.onSurfaceVariant)
            Icon(NiteIcons.ExpandMore, null, Modifier.size(18.dp).rotate(if (open) 180f else 0f), tint = colors.onSurfaceVariant)
        }
        // One size animation, with the text clipped as it folds: fading it out first left a blank band that the
        // answer below only caught up with afterwards (the "black screen" on collapse).
        AnimatedVisibility(open,
            enter = expandVertically(tween(180, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) +
                fadeIn(tween(150, delayMillis = 30)),
            exit = shrinkVertically(tween(160, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top)) {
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
                            Text(label(trace, step), style = MaterialTheme.typography.bodyMedium,
                                color = if (running) colors.onSurface else colors.onSurfaceVariant)
                            if (step.stage == Stage.Thinking && trace.thought.isNotEmpty()) {
                                // Windowed for as long as the answer is live (a retry round keeps it short too).
                                Thought(trace.thought, live, colors.onSurfaceVariant)
                            }
                            detail(trace, step, now)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant.copy(alpha = .8f))
                            }
                        }
                    }
                }
                if (!live) summary(trace)?.let {
                    Text(it, Modifier.padding(start = 24.dp, top = 10.dp), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant.copy(alpha = .8f))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Text that runs on past an edge melts into it over [fade]: the more there is beyond, up to [fade], the softer. */
internal fun Modifier.fadedEdges(scroll: ScrollState, fade: Dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val deep = minOf(fade.toPx(), size.height / 2)
        fun edge(beyond: Int, from: Float, to: Float, top: Float) {
            val seen = 1f - (beyond / deep).coerceIn(0f, 1f)
            // Eased, so no line shows where the fade begins.
            if (seen < 1f) drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = seen), .35f to Color.Black.copy(alpha = seen + (1f - seen) * .22f),
                .7f to Color.Black.copy(alpha = seen + (1f - seen) * .78f), 1f to Color.Black, startY = from, endY = to),
                topLeft = Offset(0f, top), size = size.copy(height = deep), blendMode = BlendMode.DstIn)
        }
        edge(scroll.value, 0f, deep, 0f)
        edge(scroll.maxValue - scroll.value, size.height, size.height - deep, size.height - deep)
    }

/**
 * The model's reasoning, rendered like the answer (math included). While it runs it streams in a short window that
 * scrolls: it follows the newest line, and stays put once the person scrolls back to read, until they return to the end.
 */
@Composable
private fun Thought(raw: String, running: Boolean, color: Color) {
    // Models indent their numbered notes; as markdown that would read as code-like indentation.
    val text = remember(raw) { raw.lines().joinToString("\n") { it.trimStart() } }
    val style = MaterialTheme.typography.bodyMedium
    val ink = color.copy(alpha = .85f)
    if (!running) {
        Box(Modifier.padding(top = 4.dp, bottom = 4.dp)) { RichText(text, style, ink, compact = true) }
        return
    }
    val scroll = rememberScrollState()
    LaunchedEffect(scroll) {
        var end = 0
        snapshotFlow { scroll.maxValue }.collect { max ->
            if (scroll.value >= end - 8) scroll.scrollTo(max)
            end = max
        }
    }
    Box(
        Modifier.fillMaxWidth().heightIn(max = 160.dp)
            .fadedEdges(scroll, 28.dp)
            // A drag or fling that reaches either end stops there instead of moving the conversation behind.
            .nestedScroll(ContainScroll)
            .verticalScroll(scroll),
    ) {
        Box(Modifier.padding(vertical = 4.dp)) { RichText(text, style, ink, compact = true) }
    }
}

private val ContainScroll = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
}

private fun label(trace: Trace, step: TraceStep) = when (step.stage) {
    Stage.Searching -> "Searching the web"
    Stage.Preparing -> if (step.round > 1) "Continuing the answer" else "Preparing context"
    Stage.Reading -> if (trace.file) "Reading your file" else "Reading your prompt"
    Stage.Thinking -> "Thinking it through"
    Stage.Writing -> "Writing the answer"
}

private fun detail(trace: Trace, step: TraceStep, now: Long): String? {
    val time = duration(step.start, step.end ?: now)
    val metrics = trace.rounds.getOrNull(step.round - 1)
    return when {
        step.stage == Stage.Searching && step.end != null -> when (val pages = trace.pages) {
            null, 0 -> "$time · nothing found"
            1 -> "$time · 1 page found"
            else -> "$time · $pages pages found" + if (trace.opened > 0) ", ${trace.opened} read in full" else ""
        }
        step.stage == Stage.Reading && metrics != null -> "$time · ${metrics.promptTokens} tokens"
        else -> time
    }
}

/** Totals over every round: what the model produced and how fast, as measured by the engine. */
private fun summary(trace: Trace): String? {
    if (trace.rounds.isEmpty()) return null
    val tokens = trace.rounds.sumOf { it.generatedTokens }
    val writing = trace.rounds.sumOf { (it.totalMs - it.evaluationMs).coerceAtLeast(0) }.coerceAtLeast(1)
    return "$tokens tokens · ${String.format(Locale.getDefault(), "%.1f", tokens * 1000f / writing)} tokens/s"
}

private fun duration(start: Long, end: Long?) = format(((end ?: SystemClock.elapsedRealtime()) - start).coerceAtLeast(0))

private fun format(ms: Long) = if (ms < 1000) "${ms}ms" else String.format(Locale.getDefault(), "%.1fs", ms / 1000f)

private fun seconds(ms: Long) = "${(ms / 1000).coerceAtLeast(0)}s"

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
