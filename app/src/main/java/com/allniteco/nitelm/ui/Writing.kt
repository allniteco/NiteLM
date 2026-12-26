package com.allniteco.nitelm.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult

/** True around an answer that is being written: its new words fade in. */
internal val LocalWriting = staticCompositionLocalOf { false }

/**
 * How far each paragraph of an answer has faded in. The finished message takes it over from the row that was being
 * written, so the last sentence goes on appearing instead of jumping into place.
 */
internal val LocalWritten = staticCompositionLocalOf<MutableMap<Int, Writing>?> { null }

/** How long one word takes to appear, in milliseconds. */
internal const val FADE = 380L
/** Words that arrive together follow each other this far apart, unless that would keep any waiting longer than [LATEST]. */
private const val STEP = 45L
private const val LATEST = 900L

/** Which words of a growing text are new, and when each starts to appear. */
internal class Writing {
    class Word(val start: Int, val end: Int, val born: Long)
    private var words = emptyList<Word>()
    private var length = 0

    fun grow(text: String, now: Long) {
        // Shorter: markdown marks were understood and left. What is on screen stays as it is.
        if (text.length <= length) { length = text.length; words = words.filter { it.end <= length }; return }
        val fresh = mutableListOf<IntRange>()
        var start = length
        for (i in length + 1..text.length) if (i == text.length || text[i].isWhitespace() && !text[i - 1].isWhitespace()) { fresh += start until i; start = i }
        val first = maxOf(now, (words.lastOrNull()?.born ?: -STEP) + STEP)
        val span = minOf(STEP * fresh.size, (now + LATEST - first).coerceAtLeast(0))
        words = young(now) + fresh.mapIndexed { i, r -> Word(r.first, r.last + 1, first + span * i / fresh.size) }
        length = text.length
    }

    fun young(now: Long) = words.filter { now < it.born + FADE }
}

/** What a Text needs so that its new words fade in: a modifier, and where to hand its layout. */
internal class WritingInk(val modifier: Modifier, val onLayout: (TextLayoutResult) -> Unit)

/**
 * The words are laid out once and only their ink is faded, so nothing moves and no text is measured again for the
 * animation: it costs almost nothing beside a model that is still writing.
 */
@Composable
internal fun rememberWritingInk(text: String, block: Int? = null): WritingInk? {
    if (!LocalWriting.current) return null
    val written = LocalWritten.current
    val writing = remember(written, block) { if (written != null && block != null) written.getOrPut(block) { Writing() } else Writing() }
    var now by remember { mutableLongStateOf(0L) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    remember(text, writing) { writing.apply { now = SystemClock.uptimeMillis(); grow(text, now) } }
    LaunchedEffect(text, writing) { while (writing.young(now).isNotEmpty()) withFrameNanos { now = SystemClock.uptimeMillis() } }
    return remember(writing) {
        WritingInk(Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            val laid = layout ?: return@drawWithContent
            for (word in writing.young(now)) {
                val end = minOf(word.end, laid.layoutInput.text.length)
                if (word.start >= end) continue
                val t = ((now - word.born) / FADE.toFloat()).coerceIn(0f, 1f)
                drawPath(laid.getPathForRange(word.start, end), Color.Black.copy(alpha = (1f - t) * (1f - t)), blendMode = BlendMode.DstOut)
            }
        }) { layout = it }
    }
}
