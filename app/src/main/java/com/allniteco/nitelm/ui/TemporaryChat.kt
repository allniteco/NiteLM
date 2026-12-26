package com.allniteco.nitelm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.ceil
import kotlin.math.pow

/** Measured on the reference: the ghost is there after about a third of a second, without swinging past. */
internal val ChromeSpring = spring<Float>(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = .001f)

private val GhostSize = 32.dp
private val GhostIcon = 18.dp

/** The way into a temporary chat: [progress] is 0 on the normal home screen and 1 in a temporary chat; everything follows it. */
@Stable
internal class TemporaryMotion(open: Boolean) {
    val progress = Animatable(if (open) 1f else 0f)
    var button by mutableStateOf(Offset.Zero)
    var home by mutableStateOf(Offset.Zero)

    /** How far a part that moves between [from] and [to] of the way has come. */
    fun part(from: Float, to: Float) = ((progress.value - from) / (to - from)).coerceIn(0f, 1f)
}

/** The outline of a ghost 32 units wide and high: the dome of NiteLM's own face over a scalloped hem. */
private val ghostBody = Path().apply {
    moveTo(0f, 16f)
    arcTo(Rect(0f, 0f, 32f, 32f), 180f, 180f, false)
    lineTo(32f, 27.5f)
    cubicTo(32f, 30.5f, 30f, 32f, 28f, 32f)
    quadraticTo(26f, 32f, 24.5f, 30.5f)
    lineTo(21.3f, 27.8f)
    lineTo(18.2f, 30.8f)
    quadraticTo(16f, 33f, 13.8f, 30.8f)
    lineTo(10.7f, 27.8f)
    lineTo(7.5f, 30.5f)
    quadraticTo(6f, 32f, 4f, 32f)
    cubicTo(2f, 32f, 0f, 30.5f, 0f, 27.5f)
    close()
}

/** An outline that fills in as [fill] goes from 0 to 1, leaning by [tilt] degrees. */
private fun DrawScope.ghost(center: Offset, width: Float, tilt: Float, fill: Float, ink: Color, cut: Color) {
    val unit = width / 32f
    withTransform({
        translate(center.x - width / 2, center.y - width / 2)
        rotate(tilt, Offset(width / 2, width / 2))
        scale(unit, unit, Offset.Zero)
    }) {
        if (fill > 0f) drawPath(ghostBody, ink.copy(alpha = ink.alpha * fill))
        drawPath(ghostBody, ink, style = Stroke(1.8.dp.toPx() / unit, join = StrokeJoin.Round))
        val eyes = lerp(ink, cut, fill)
        listOf(10.5f, 21.5f).forEach { drawRoundRect(eyes, Offset(it - 1.9f, 12.4f), Size(3.8f, 6.4f), androidx.compose.ui.geometry.CornerRadius(1.9f)) }
    }
}

/** The ghost on its way between the header button and the middle of the screen; still, it is drawn where it rests. */
@Composable
internal fun GhostFlight(motion: TemporaryMotion) {
    val ink = MaterialTheme.colorScheme.onSurface
    val cut = MaterialTheme.colorScheme.background
    var origin by remember { mutableStateOf(Offset.Zero) }
    Canvas(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val p = motion.progress.value.coerceIn(0f, 1f)
        if (p <= 0f || p >= 1f) return@Canvas
        // Sideways it is ahead of its fall, which bends the path.
        val side = 1f - (1f - p).pow(1.65f)
        val at = Offset(motion.button.x + (motion.home.x - motion.button.x) * side, motion.button.y + (motion.home.y - motion.button.y) * p) - origin
        val lean = 24f * (1f - p).pow(.6f) * (p * 12f).coerceAtMost(1f) * if (motion.button.x >= motion.home.x) 1 else -1
        ghost(at, lerp(GhostIcon, GhostSize, p).toPx(), lean, motion.part(.12f, .5f), ink, cut)
    }
}

/** What the home screen says in a temporary chat. */
@Composable
internal fun TemporaryNote(motion: TemporaryMotion, learnMore: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    val cut = colors.background
    Column(modifier.widthIn(max = 280.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(GhostSize).onGloballyPositioned { motion.home = it.boundsInRoot().center }) {
            if (motion.progress.value >= 1f) ghost(center, size.width, 0f, 1f, ink, cut)
        }
        Column(Modifier.graphicsLayer {
            val shown = motion.part(.55f, .95f)
            alpha = shown
            translationY = (1f - shown) * 8.dp.toPx()
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(16.dp))
            Text("Temporary chat", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(8.dp))
            Text("Temporary chats stay out of your history, memory and search, and are gone once you leave them.",
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Text("Learn more", Modifier.clickable(role = Role.Button, onClick = learnMore).heightIn(min = NiteChrome.actionTarget).wrapContentHeight().padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textDecoration = TextDecoration.Underline)
        }
    }
}

/** Reference: search and the temporary chat share one capsule, cut in two; the ghost's half squares off while its chat is open. */
@Composable
internal fun HomeActions(motion: TemporaryMotion, temporary: Boolean, onSearch: () -> Unit, searchPlace: (Rect) -> Unit, onTemporary: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.height(NiteChrome.actionTarget), horizontalArrangement = Arrangement.spacedBy(HomeActionsGap), verticalAlignment = Alignment.CenterVertically) {
        HalfAction("Search chats", { AbsoluteOrStart(22f, 8f, 8f, 22f) }, onSearch, Modifier.onGloballyPositioned { searchPlace(it.boundsInRoot()) }) {
            androidx.compose.material3.Icon(NiteIcons.Search, null, Modifier.size(24.dp))
        }
        HalfAction(if (temporary) "Leave temporary chat" else "Temporary chat",
            { val outer = 22f - 10f * motion.progress.value.coerceIn(0f, 1f); val inner = 8f + 4f * motion.progress.value.coerceIn(0f, 1f); AbsoluteOrStart(inner, outer, outer, inner) },
            onTemporary, Modifier.onGloballyPositioned { motion.button = it.boundsInRoot().center }) {
            Canvas(Modifier.size(24.dp)) {
                val p = motion.progress.value
                if (p <= 0f) ghost(center, GhostIcon.toPx(), 0f, 0f, ink, ink)
                else {
                    // The cross turns into place as it appears.
                    val shown = motion.part(.1f, .5f)
                    val arm = 7.dp.toPx() * (.7f + .3f * shown)
                    rotate(-45f * (1f - shown)) {
                        listOf(1f, -1f).forEach { drawLine(ink.copy(alpha = shown), center + Offset(-arm, -arm * it), center + Offset(arm, arm * it), 1.8.dp.toPx(), StrokeCap.Round) }
                    }
                }
            }
        }
    }
}

internal val HomeActionsGap = 2.dp

@Suppress("FunctionName")
private fun AbsoluteOrStart(topStart: Float, topEnd: Float, bottomEnd: Float, bottomStart: Float) =
    androidx.compose.foundation.shape.RoundedCornerShape(topStart.dp, topEnd.dp, bottomEnd.dp, bottomStart.dp)

@Composable
private fun HalfAction(label: String, shape: () -> Shape, onClick: () -> Unit, modifier: Modifier, icon: @Composable () -> Unit) {
    val border = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier.size(NiteChrome.chromeVisual).graphicsLayer { this.shape = shape(); clip = true }.background(chromeSurface())
            .drawWithContent { drawContent(); drawOutline(shape().createOutline(size, layoutDirection, this), border, style = Stroke(2.dp.toPx())) }
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { icon() }
}

/**
 * The line around the message box. In a temporary chat it is dashed: from the middle of the top the dashes run down both
 * sides and meet below, brightest where they are being laid. [dashed] is how far they have come.
 */
internal fun Modifier.temporaryOutline(shape: Shape, solid: Color, ink: Color, dashed: () -> Float) = drawWithCache {
    val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val measure = PathMeasure().apply { setPath(outline, true) }
    val length = measure.length
    // The outline may start anywhere: the dashes start at the middle of its top edge.
    val start = (0..240).map { it / 240f * length }.minByOrNull { d -> measure.getPosition(d).let { if (it.y < size.height / 2) kotlin.math.abs(it.x - size.width / 2) else Float.MAX_VALUE } } ?: 0f
    val half = length / 2
    val period = if (half > 0f) half / ceil(half / 11.dp.toPx()) else 1f
    val on = period * .55f
    // Half of a line drawn on the edge is clipped away.
    val line = 2.dp.toPx()
    fun piece(from: Float, to: Float) = Path().also { piece ->
        val a = ((from % length) + length) % length
        val b = a + (to - from)
        measure.getSegment(a, minOf(b, length), piece, true)
        if (b > length) measure.getSegment(0f, b - length, piece, true)
    }
    onDrawWithContent {
        drawContent()
        val way = dashed().coerceIn(0f, 1f)
        if (way <= 0f || length <= 0f) drawPath(outline, solid, style = Stroke(line))
        else {
            val reach = half * way
            if (way < 1f) drawPath(piece(start + reach, start + length - reach), solid, style = Stroke(line))
            fun dashes(from: Float, to: Float, phase: Float, color: Color) =
                drawPath(piece(from, to), color, style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(on, period - on), phase)))
            fun phaseFrom(distance: Float) = (((on / 2 + distance) % period) + period) % period
            dashes(start, start + reach, phaseFrom(0f), ink.copy(alpha = .55f))
            dashes(start - reach, start, phaseFrom(-reach), ink.copy(alpha = .55f))
            if (way < 1f) {
                val head = minOf(reach, 60.dp.toPx())
                dashes(start + reach - head, start + reach, phaseFrom(reach - head), ink)
                dashes(start - reach, start - reach + head, phaseFrom(-reach), ink)
            }
        }
    }
}
