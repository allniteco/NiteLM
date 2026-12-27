package com.allniteco.nitelm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.R
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.delay

private const val TITLE = "NiteLM by AllNite Co."
private const val PROMPT = "> "
private const val LINE = PROMPT + TITLE
/** What the letters turn into; the first two are the bits that fall. */
private const val CODE = "01{}<>/;=+*#"
/** Of the ending's time, how much it takes to cross the line; and of one letter's share, how much it spends as code before it falls. */
private const val SWEEP = .4f
private const val SCRAMBLE = .35f
/** Bits in one falling column. */
private const val TRAIL = 5

/**
 * The opening's title, typed under the bot at a terminal prompt; then each letter flickers into code and falls away as
 * bits. It covers Home, which loads behind it, takes every touch, and clears [LaunchHandoff.title] when it is done.
 */
@Composable
internal fun LaunchTitle(handoff: LaunchHandoff) {
    val at = handoff.title ?: return
    val density = LocalDensity.current
    val ink = MaterialTheme.colorScheme.onBackground
    val measurer = rememberTextMeasurer()
    // Sized in dp, so a large text setting cannot push it off the screen. Every glyph is as wide as the next.
    val glyphs = remember(measurer, density) {
        val style = with(density) { TextStyle(fontFamily = FontFamily(Font(R.font.jetbrains_mono)), fontSize = 18.dp.toSp()) }
        (LINE + CODE).toSet().associateWith { measurer.measure(it.toString(), style) }
    }
    // How far each column falls, so the line breaks up unevenly.
    val falls = remember { List(LINE.length) { .6f + Random.nextFloat() * .8f } }
    var typed by remember { mutableIntStateOf(0) }
    var ending by remember { mutableStateOf(false) }
    val end = remember { Animatable(0f) }
    val caret by rememberInfiniteTransition(label = "caret").animateFloat(0f, 1f, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "caret")
    LaunchedEffect(Unit) {
        for (i in 1..TITLE.length) {
            typed = i
            handoff.typed = i / TITLE.length.toFloat()
            delay(14)
        }
        // Just long enough to read it.
        delay(350)
        ending = true
        handoff.leaving = true
        end.animateTo(1f, tween(500, easing = LinearEasing))
        handoff.title = null
    }
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = TITLE }.pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
        },
    ) {
        val cell = glyphs.getValue('0').size
        val w = cell.width.toFloat()
        val h = cell.height.toFloat()
        val p = end.value
        // The code changes about 20 times a second, not every frame.
        val tick = (p * 10).toInt()
        // On whole pixels: between two, every letter is smeared.
        translate((at.x - LINE.length * w / 2).roundToInt().toFloat(), at.y.roundToInt().toFloat()) {
            fun glyph(char: Char, x: Float, y: Float, alpha: Float) {
                if (alpha > 0f) drawText(glyphs.getValue(char), ink, Offset(x, y), alpha = alpha)
            }
            for (i in 0 until PROMPT.length + typed) {
                val x = i * w
                val rest = if (i < PROMPT.length) .5f else 1f
                val t = if (ending) (p - i / LINE.length.toFloat() * SWEEP) / (1f - SWEEP) else -1f
                when {
                    t < 0f -> glyph(LINE[i], x, 0f, rest)
                    LINE[i] == ' ' -> Unit
                    t < SCRAMBLE -> glyph(CODE[(i * 7 + tick * 5) % CODE.length], x, 0f, rest)
                    t < 1f -> {
                        val fall = (t - SCRAMBLE) / (1f - SCRAMBLE)
                        val y = fall * fall * falls[i] * h * 7
                        // The lowest bit leads; the ones above it are fainter and start where the letter was.
                        for (k in 0 until TRAIL) {
                            val above = y - k * h * .85f
                            if (above >= 0f) glyph(CODE[(i + k + tick) % 2], x, above, rest * (1f - fall) * (1f - k / TRAIL.toFloat()))
                        }
                    }
                }
            }
            // A terminal's block cursor: solid while typing, blinking while it waits.
            if (!ending && (typed in 1 until TITLE.length || caret < .5f)) {
                drawRect(ink, Offset((PROMPT.length + typed) * w + 1.dp.toPx(), h * .12f), Size(w * .9f, h * .76f))
            }
        }
    }
}
