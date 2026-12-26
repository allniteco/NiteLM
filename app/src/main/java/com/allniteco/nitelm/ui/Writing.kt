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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection

/** True around an answer that is being written: its new words fade in. */
internal val LocalWriting = staticCompositionLocalOf { false }

/**
 * How far each paragraph of an answer has faded in. The finished message takes it over from the row that was being
 * written, so the last sentence goes on appearing instead of jumping into place.
 */
internal val LocalWritten = staticCompositionLocalOf<MutableMap<Int, Writing>?> { null }

/** How long a letter takes from nothing to full ink, in milliseconds. */
internal const val FADE = 520L
/** The stroke's own pace, per letter. */
private const val PACE = 10f
/** The breath after a phrase, in letters. */
private const val BREATH = 7
/** No word is ever kept waiting longer than this, however many arrive at once. */
private const val LATEST = 450L
/** Words that keep arriving are spread over the time until the next ones, up to this long, so the stroke never stops and starts. */
private const val STRETCH = 220f

/**
 * Which words of a growing text are new, and when the stroke of ink reaches each. It moves evenly through a phrase,
 * from the first letter of a word ([Word.born]) to its last ([Word.until]), and takes a breath where the phrase ends.
 */
internal class Writing {
    class Word(val start: Int, val end: Int, val born: Long, val until: Long)
    private var words = emptyList<Word>()
    private var length = 0
    private var last = 0L
    private var gap = 0f

    fun grow(text: String, now: Long) {
        // Shorter: markdown marks were understood and left. What is on screen stays as it is.
        if (text.length <= length) { length = text.length; words = words.filter { it.end <= length }; return }
        val fresh = mutableListOf<IntRange>()
        var start = length
        for (i in length + 1..text.length) if (i == text.length || text[i].isWhitespace() && !text[i - 1].isWhitespace()) { fresh += start until i; start = i }
        if (length > 0) (now - last).toFloat().coerceAtMost(600f).let { gap = if (gap == 0f) it else gap + (it - gap) * .4f }
        last = now
        val breaths = fresh.map { if (text[it.last] in PHRASE_END) BREATH else 0 }
        val total = (fresh.sumOf { it.last - it.first + 1 } + breaths.sum()).toFloat()
        val first = maxOf(now, words.lastOrNull()?.until ?: 0)
        val span = maxOf(total * PACE, gap.coerceAtMost(STRETCH)).coerceAtMost((now + LATEST - first).coerceAtLeast(0).toFloat())
        var written = 0
        words = young(now) + fresh.mapIndexed { i, r ->
            val born = first + (span * written / total).toLong()
            written += r.last - r.first + 1
            Word(r.first, r.last + 1, born, first + (span * written / total).toLong()).also { written += breaths[i] }
        }
        length = text.length
    }

    fun young(now: Long) = words.filter { now < it.until + FADE }

    private companion object { const val PHRASE_END = ".,;:!?…—–)।、。" }
}

/** What a Text needs so that its new words fade in: a modifier, and where to hand its layout. */
internal class WritingInk(val modifier: Modifier, val onLayout: (TextLayoutResult) -> Unit)

/**
 * The words are laid out once and only their ink is faded, along the line, so nothing moves and no text is measured
 * again for the animation: it costs almost nothing beside a model that is still writing.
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
            layout?.let { dry(it, writing.young(now), now) }
        }) { layout = it }
    }
}

/** Takes away the ink that is not there yet: all of it ahead of the stroke, less and less behind. */
private fun DrawScope.dry(laid: TextLayoutResult, words: List<Writing.Word>, now: Long) {
    fun missing(at: Long): Color {
        val t = ((now - at) / FADE.toFloat()).coerceIn(0f, 1f)
        return Color.Black.copy(alpha = 1f - t * t * (3f - 2f * t))
    }
    val length = laid.layoutInput.text.length
    var word = 0
    while (word < words.size && words[word].start < length) {
        val line = laid.getLineForOffset(words[word].start)
        val lineEnd = laid.getLineEnd(line)
        // All the words that start on this line, as one gradient, so there is no seam between them.
        val from = word
        while (word < words.size && words[word].start < minOf(lineEnd, length)) word++
        val here = words.subList(from, word)
        if (here.isEmpty()) return
        val top = laid.getLineTop(line)
        val height = laid.getLineBottom(line) - top
        val rtl = (here.first().start until minOf(here.last().end, length)).any { laid.getBidiRunDirection(it) == ResolvedTextDirection.Rtl }
        if (rtl || here.last().end > lineEnd) {
            // Right-to-left text, or a word broken over two lines: word by word.
            for (w in here) drawPath(laid.getPathForRange(w.start, minOf(w.end, length)), missing((w.born + w.until) / 2), blendMode = BlendMode.DstOut)
            continue
        }
        val left = laid.getHorizontalPosition(here.first().start, true)
        val right = maxOf(laid.getLineRight(line), left + 1f)
        val stops = buildList {
            add(0f to missing(here.first().born))
            for (w in here) {
                val x = if (w.end >= minOf(lineEnd, length)) right else laid.getHorizontalPosition(w.end, true)
                add(((x - left) / (right - left)).coerceIn(last().first, 1f) to missing(w.until))
            }
        }
        drawRect(Brush.horizontalGradient(*stops.toTypedArray(), startX = left, endX = right), Offset(left, top),
            Size(size.width - left, height), blendMode = BlendMode.DstOut)
    }
}
