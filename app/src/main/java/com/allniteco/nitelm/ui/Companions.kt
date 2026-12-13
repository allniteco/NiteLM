package com.allniteco.nitelm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class CompanionGroup(val title: String, val blurb: String) {
    Everyday("Everyday", "Friendly companions for calm, daily assistance"),
    Pro("Pro", "Focused companions for work, code, knowledge and privacy"),
    Playful("Playful", "Expressive little companions with warmth and imagination"),
}

/**
 * NiteLM Live's voice companions: the NiteLM bot (the same dome silhouette and face as the home screen's bot) in each
 * companion's colours and with its prop. Cosmetic only: no effect on the model or the voice. [accent] also tints the smoke.
 */
internal enum class VoiceCompanion(val group: CompanionGroup, val role: String, body: Long, accent: Long) {
    Halo(CompanionGroup.Everyday, "The uplifting companion", 0xFFF8F1E6, 0xFFF1C25A),
    Pebble(CompanionGroup.Everyday, "The grounding buddy", 0xFFA3A9B8, 0xFF7DBA6A),
    Bloom(CompanionGroup.Everyday, "The wellness friend", 0xFF92D888, 0xFFF7C948),
    Echo(CompanionGroup.Everyday, "The listening partner", 0xFFA9A6F6, 0xFF4F66EA),
    Scout(CompanionGroup.Everyday, "The daily explorer", 0xFFF7C866, 0xFFC79E72),
    Glint(CompanionGroup.Everyday, "The focus helper", 0xFFBCDDFF, 0xFFBBAAFF),
    Mellow(CompanionGroup.Everyday, "The rest companion", 0xFF8A82E0, 0xFF4E46A0),
    Coco(CompanionGroup.Everyday, "The cozy companion", 0xFFF2D8BC, 0xFFD68A60),
    Piko(CompanionGroup.Everyday, "The handy assistant", 0xFFBDC6FF, 0xFF62DFF6),
    Haven(CompanionGroup.Everyday, "The privacy guardian", 0xFFA9A7F4, 0xFF4D51CB),
    Vault(CompanionGroup.Pro, "Your private and secure assistant", 0xFFCDCCF8, 0xFF4D5AD6),
    Syntax(CompanionGroup.Pro, "The coding co-pilot", 0xFFC7C9F7, 0xFF68E1F6),
    Orbit(CompanionGroup.Pro, "The research and knowledge scout", 0xFF9198F3, 0xFF62CBF8),
    Pulse(CompanionGroup.Pro, "Your work and productivity partner", 0xFFD0D4F4, 0xFF3FD892),
    Quill(CompanionGroup.Pro, "The note-taking and idea organizer", 0xFFEDEBF8, 0xFF544DDD),
    Frame(CompanionGroup.Pro, "Your visual and design assistant", 0xFFCDCFF6, 0xFFF3B845),
    Nova(CompanionGroup.Pro, "The focus and flow companion", 0xFFF6EDE0, 0xFF5B75F1),
    Shell(CompanionGroup.Pro, "A safe, controlled workspace", 0xFF86A1F2, 0xFF62D4F6),
    Still(CompanionGroup.Pro, "The rest and recharge companion", 0xFFBEBDF4, 0xFF574CBA),
    Mode(CompanionGroup.Pro, "The creative studio companion", 0xFFF0BEDD, 0xFF7254CC),
    Drift(CompanionGroup.Playful, "The calm companion", 0xFFDDE2FF, 0xFF9EABFF),
    Neko(CompanionGroup.Playful, "The playful friend", 0xFFCBBBF6, 0xFF7653D8),
    Terra(CompanionGroup.Playful, "The sustainable guide", 0xFF74CA72, 0xFF41A04B),
    Luna(CompanionGroup.Playful, "The nighttime co-thinker", 0xFF5D53CE, 0xFFF5D883),
    Muse(CompanionGroup.Playful, "The creative spark", 0xFFF7C9D6, 0xFF9F83EC),
    Sprig(CompanionGroup.Playful, "The growing partner", 0xFFA2E594, 0xFF59B859),
    Puff(CompanionGroup.Playful, "The whimsical drifter", 0xFFE7CEF7, 0xFFF6D166),
    Spark(CompanionGroup.Playful, "The idea igniter", 0xFFFFD663, 0xFFFFA126),
    Jelly(CompanionGroup.Playful, "The curious explorer", 0xFF94A8FF, 0xFF7DD4FF),
    Luma(CompanionGroup.Playful, "The guiding light", 0xFFFFD98A, 0xFF433F78);

    val body = Color(body)
    val accent = Color(accent)

    /** The companion's signature colour, which Live's stage and the picker take on: its body, or its accent when the body is near-neutral. */
    val tint = if (chroma(this.body) < .15f) this.accent else this.body

    companion object {
        val Default = Echo
        fun named(name: String?) = entries.firstOrNull { it.name == name } ?: Default
    }
}

/**
 * How a companion stands this frame, in a 100-unit box. [bob] lifts it (negative is up), [squash] widens it (negative
 * stretches it), [tilt] leans it (degrees), [blink] closes open eyes, [lookX]/[lookY] move them (-1..1). The face blends
 * continuously like the home bot's: [sleep] closes the eyes into resting arcs and settles the body, [think] turns them
 * into dots with a third bouncing between them and raises the dome, [talk] opens the mouth, [awake] opens eyes that are
 * closed in contentment (Echo, Mellow, Still, Luna). [glow] (0..1) follows the voice in props; [t] (seconds) moves props.
 */
internal data class CompanionPose(
    val bob: Float = 0f, val squash: Float = 0f, val tilt: Float = 0f, val blink: Float = 0f,
    val lookX: Float = 0f, val lookY: Float = 0f, val sleep: Float = 0f, val think: Float = 0f, val talk: Float = 0f,
    val awake: Boolean = false, val glow: Float = 0f, val t: Float = 0f,
) {
    companion object { val Still = CompanionPose() }
}

/** A companion drawn to fit [modifier]'s size; [pose] is read while drawing, so changing it only redraws. */
@Composable
internal fun CompanionView(companion: VoiceCompanion, modifier: Modifier, pose: () -> CompanionPose = { CompanionPose.Still }) {
    val dark = LocalDarkAppearance.current
    // A cached hardware layer: the window redraws every frame while anything animates, and this keeps a still companion
    // to one texture draw instead of replaying its few dozen gradient and path operations.
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { drawCompanion(companion, pose(), dark) }
}

internal fun DrawScope.drawCompanion(c: VoiceCompanion, pose: CompanionPose, dark: Boolean) {
    drawCompanionShadow(pose, dark)
    inBox {
        val q = pose.squash.coerceIn(-1f, 1f) * .05f
        withTransform({
            translate(0f, pose.bob + 3f * pose.sleep)
            rotate(pose.tilt, Offset(50f, 86f))
            scale(1f + q, 1f - q, Offset(50f, 86f))
        }) { character(c, pose) }
    }
}

/** Draws in the 100-unit box, centred in the canvas. */
private inline fun DrawScope.inBox(block: DrawScope.() -> Unit) {
    val s = size.minDimension / 100f
    translate((size.width - 100f * s) / 2f, (size.height - 100f * s) / 2f) { scale(s, s, pivot = Offset.Zero) { block() } }
}

/** A soft contact shadow, smaller and fainter as the companion lifts. */
internal fun DrawScope.drawCompanionShadow(pose: CompanionPose, dark: Boolean) = inBox {
    val lift = (-pose.bob - 3f * pose.sleep).coerceIn(-5f, 9f)
    val w = 56f - lift * 1.8f
    val shadow = Color.Black.copy(alpha = (if (dark) .5f else .14f) * (1f - lift * .05f))
    drawOval(Brush.radialGradient(listOf(shadow, shadow.copy(alpha = 0f)), Offset(50f, 92f), w / 2f), Offset(50f - w / 2f, 87.5f), Size(w, 9f))
}

/** The companion without its shadow or pose transform, for a layer that applies the transform itself. */
internal fun DrawScope.drawCompanionBody(c: VoiceCompanion, pose: CompanionPose) = inBox { character(c, pose) }

private fun chroma(c: Color) = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)

// ------------------------------------------------------------------ the shared bot (from the home screen's PeekBot)

private const val L = 20f
private const val R = 80f
private const val BASE = 86f
private const val EYE_Y = 55f

/** PeekBot's silhouette scaled into the 100-unit box: a dome over straight sides and softly rounded base corners. */
private fun botPath(stretch: Float = 0f): Path { val k = (stretch * 32f).roundToInt(); return bodies.getOrPut(k) { buildBot(k / 32f) } }

// The same Path object every frame lets the renderer reuse its tessellation; stretch is quantised to 1/32 for that.
private val bodies = HashMap<Int, Path>()
private val caps = HashMap<Triple<Int, Float, Float>, Path>()

private fun buildBot(stretch: Float) = Path().apply {
    val top = 17.25f - 5f * stretch
    val shoulder = 53.5f - 1.2f * stretch
    val low = 73.5f
    moveTo(L, low); lineTo(L, shoulder)
    cubicTo(L, top, R, top, R, shoulder)
    lineTo(R, low); quadraticTo(R, BASE, R - 12.5f, BASE)
    lineTo(L + 12.5f, BASE); quadraticTo(L, BASE, L, low); close()
}

private val Ink = Color(0xFF1D1A3A)
private val Night = Color(0xFF1B1E44)
private val Gold = Color(0xFFF3C559)
private val Cyan = Color(0xFF74E8FF)
private val Blush = Color(0xFFFF8FAA)

private fun Color.lift(f: Float) = lerp(this, Color.White, f)
private fun Color.sink(f: Float) = lerp(this, Color.Black, f)
private fun wave(t: Float, speed: Float, offset: Float = 0f) = sin(t * speed + offset)

/**
 * The bot's body in a soft, lit material: a diagonal light-to-deep wash, a broad specular bloom on the dome, a gentle
 * occlusion toward the edges and a faint bounce light along the bottom. No outlines: every edge is a gradient.
 */
private fun DrawScope.botBody(base: Color, stretch: Float, alpha: Float = 1f): Path {
    val path = botPath(stretch)
    drawPath(path, Brush.linearGradient(listOf(base.lift(.42f), base, base.sink(.16f)), Offset(24f, 22f), Offset(76f, 90f)), alpha)
    // Each layer fills the body with a gradient that fades out inside it: the look of clipped light without a clip.
    drawPath(path, Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, base.sink(.22f).copy(alpha = .55f * alpha)),
        Offset(46f, 46f), 52f))
    drawPath(path, Brush.radialGradient(listOf(Color.White.copy(alpha = .7f * alpha), Color.White.copy(alpha = 0f)), Offset(38f, 31f), 20f))
    drawPath(path, Brush.radialGradient(listOf(Color.White.copy(alpha = .9f * alpha), Color.White.copy(alpha = 0f)), Offset(36f, 30f), 5f))
    drawPath(path, Brush.radialGradient(listOf(base.lift(.5f).copy(alpha = .45f * alpha), Color.Transparent), Offset(50f, 92f), 26f))
    // A rim of light along the upper-left edge, where the key light grazes the soft material.
    drawPath(path, Brush.linearGradient(listOf(Color.White.copy(alpha = .5f * alpha), Color.White.copy(alpha = 0f)), Offset(22f, 22f), Offset(52f, 58f)),
        style = Stroke(1.4f))
    return path
}

private enum class Eyes { Open, Happy, Content, Wink }

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * The face, as on the home bot: capsule eyes that close into arcs, become dots with a bouncing middle dot while
 * thinking, and a mouth that opens with the voice. [style] is the companion's resting expression.
 */
private fun DrawScope.face(p: CompanionPose, style: Eyes, color: Color = Ink, cx: Float = 50f, cy: Float = EYE_Y, gap: Float = 12.5f,
    blush: Boolean = false) {
    val dx = p.lookX * 2.6f * (1f - p.think)
    val dy = p.lookY * 1.8f * (1f - p.think) + 1.5f * p.sleep
    val resting = if (style == Eyes.Content && p.awake) Eyes.Open else style
    // How shut the eyes are (1 = arcs), and the arcs' bend: + a happy ∩, - a resting ∪.
    val closed = max(p.sleep, if (resting == Eyes.Happy || resting == Eyes.Content) 1f - p.think else 0f)
    val bend = if (p.sleep > .5f || resting == Eyes.Content) -2.6f else 3.4f
    val w = 7f
    for (side in listOf(-1f, 1f)) {
        val x = cx + side * gap + dx
        val wink = resting == Eyes.Wink && side > 0 && p.sleep < .5f && p.think < .5f
        val shut = if (wink) 1f else closed
        val open = (1f - shut) * (1f - p.blink.coerceIn(0f, 1f) * .9f)
        val bounce = if (p.think > .01f) -2.4f * p.think * max(0f, wave(p.t, 9f, if (side < 0) 0f else 1.8f)) else 0f
        val y = cy + dy + bounce
        val shown = ((open - .1f) / .25f).coerceIn(0f, 1f)
        if (shown > 0f) {
            val h = lerpF(max(w * .5f, 13f * open), w, p.think)
            // A glossy eye: a faint glow at the bottom of the iris, a bright catchlight up top and a small one below.
            drawRoundRect(Brush.verticalGradient(listOf(color, color, color.lift(.22f)), y - h / 2f, y + h / 2f),
                Offset(x - w / 2f, y - h / 2f), Size(w, h), CornerRadius(w / 2f), alpha = color.alpha * shown)
            if (h > 7f) {
                drawCircle(Color.White.copy(alpha = .9f * shown), 1.45f, Offset(x - 1.15f, y - h / 2f + 2.9f))
                drawCircle(Color.White.copy(alpha = .45f * shown), .7f, Offset(x + 1.3f, y + h / 2f - 2.6f))
            }
        }
        if (shown < 1f) {
            val k = 1f - shown
            if (wink) drawPath(Path().apply { moveTo(x + 3.2f, y - 3.8f); lineTo(x - 2.6f, y); lineTo(x + 3.2f, y + 3.8f) },
                color.copy(alpha = color.alpha * k), style = Stroke(2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            else drawPath(Path().apply { moveTo(x - 4.6f, y); quadraticTo(x, y - 2f * bend, x + 4.6f, y) },
                color.copy(alpha = color.alpha * k), style = Stroke(2.8f, cap = StrokeCap.Round))
        }
    }
    if (p.think > .01f) {
        val bounce = -2.4f * max(0f, wave(p.t, 9f, .9f))
        drawCircle(color.copy(alpha = color.alpha * p.think), 2.6f * p.think, Offset(cx, cy + bounce * p.think))
    }
    if (blush) for (side in listOf(-1f, 1f)) {
        val x = cx + side * (gap + 5.5f)
        drawOval(Brush.radialGradient(listOf(Blush.copy(alpha = .55f), Blush.copy(alpha = 0f)), Offset(x, cy + 8.5f), 5f),
            Offset(x - 5f, cy + 6f), Size(10f, 5f))
    }
    if (p.talk > .02f) {
        val h = 1.8f + 4.6f * p.talk
        val mw = 9f + 3f * p.talk
        drawRoundRect(color, Offset(cx - mw / 2f + dx * .4f, cy + 12.5f - h / 2f), Size(mw, h), CornerRadius(h / 2f))
    }
}

// ------------------------------------------------------------------ soft props

/** Any prop shape in a soft material: a vertical light-to-deep wash and a gentle highlight, no outline. */
private fun DrawScope.soft(path: Path, base: Color, top: Float, bottom: Float, alpha: Float = 1f) {
    drawPath(path, Brush.verticalGradient(listOf(base.lift(.38f), base, base.sink(.14f)), top, bottom), alpha)
    val b = path.getBounds()
    drawPath(path, Brush.radialGradient(listOf(Color.White.copy(alpha = .55f * alpha), Color.White.copy(alpha = 0f)),
        Offset(b.left + b.width * .38f, b.top + b.height * .28f), max(b.width, b.height) * .45f))
}

private fun DrawScope.softRect(l: Float, t: Float, r: Float, b: Float, rad: Float, base: Color, alpha: Float = 1f) =
    soft(Path().apply { addRoundRect(RoundRect(l, t, r, b, CornerRadius(rad))) }, base, t, b, alpha)

private fun DrawScope.ball(cx: Float, cy: Float, r: Float, base: Color) {
    drawCircle(Brush.radialGradient(listOf(base.lift(.55f), base, base.sink(.2f)), Offset(cx - r * .35f, cy - r * .4f), r * 1.6f), r, Offset(cx, cy))
}

private fun oval(cx: Float, cy: Float, r: Float) = Path().apply { addOval(Rect(Offset(cx, cy), r)) }

// Overlapping ovals wound the same way fill as their union, so no path boolean op is needed every frame.
private fun blob(vararg circles: Triple<Float, Float, Float>) = Path().apply { for ((x, y, r) in circles) addOval(Rect(Offset(x, y), r)) }

private val crescents = HashMap<Triple<Float, Float, Float>, Path>()

/** Crescents need a boolean op, so each one is built once and reused (every call site passes fixed numbers). */
private fun crescent(cx: Float, cy: Float, r: Float) = crescents.getOrPut(Triple(cx, cy, r)) {
    Path().apply { op(oval(cx, cy, r), oval(cx + r * .55f, cy - r * .35f, r * .88f), PathOperation.Difference) }
}

/** A four-pointed twinkle that breathes and turns slowly with [t]. */
private fun DrawScope.sparkle(cx: Float, cy: Float, r: Float, color: Color, t: Float = 0f, offset: Float = 0f) {
    val k = r * (.78f + .22f * wave(t, 2.1f, offset))
    rotate(8f * wave(t, .7f, offset), Offset(cx, cy)) {
        drawPath(Path().apply {
            moveTo(cx, cy - k); quadraticTo(cx + k * .14f, cy - k * .14f, cx + k, cy); quadraticTo(cx + k * .14f, cy + k * .14f, cx, cy + k)
            quadraticTo(cx - k * .14f, cy + k * .14f, cx - k, cy); quadraticTo(cx - k * .14f, cy - k * .14f, cx, cy - k); close()
        }, color)
    }
}

private fun star(cx: Float, cy: Float, outer: Float, inner: Float) = Path().apply {
    for (i in 0 until 10) {
        val a = (-90f + i * 36f) * PI.toFloat() / 180f
        val r = if (i % 2 == 0) outer else inner
        if (i == 0) moveTo(cx + cos(a) * r, cy + sin(a) * r) else lineTo(cx + cos(a) * r, cy + sin(a) * r)
    }
    close()
}

/** A star with rounded points: filled, then traced with a wide round-joined stroke of the same paint. */
private fun DrawScope.softStar(cx: Float, cy: Float, outer: Float, color: Color) {
    val path = star(cx, cy, outer * .82f, outer * .4f)
    val brush = Brush.verticalGradient(listOf(color.lift(.4f), color, color.sink(.1f)), cy - outer, cy + outer)
    drawPath(path, brush)
    drawPath(path, brush, style = Stroke(outer * .32f, join = StrokeJoin.Round))
}

private fun shield(cx: Float, cy: Float, w: Float, h: Float) = Path().apply {
    moveTo(cx, cy - h / 2f)
    quadraticTo(cx + w * .3f, cy - h * .4f, cx + w / 2f, cy - h * .36f)
    lineTo(cx + w / 2f, cy - h * .02f)
    quadraticTo(cx + w * .46f, cy + h * .34f, cx, cy + h / 2f)
    quadraticTo(cx - w * .46f, cy + h * .34f, cx - w / 2f, cy - h * .02f)
    lineTo(cx - w / 2f, cy - h * .36f)
    quadraticTo(cx - w * .3f, cy - h * .4f, cx, cy - h / 2f)
    close()
}

private fun DrawScope.lock(cx: Float, cy: Float, k: Float) {
    drawArc(Color.White, 180f, 180f, false, Offset(cx - 3f * k, cy - 6.4f * k), Size(6f * k, 7f * k), style = Stroke(1.8f * k, cap = StrokeCap.Round))
    drawRoundRect(Color.White, Offset(cx - 4.6f * k, cy - 2.6f * k), Size(9.2f * k, 7.6f * k), CornerRadius(2f * k))
    drawCircle(Night.copy(alpha = .55f), 1.1f * k, Offset(cx, cy + 1f * k))
}

private fun DrawScope.leaf(cx: Float, cy: Float, w: Float, h: Float, angle: Float, color: Color) = rotate(angle, Offset(cx, cy)) {
    val path = Path().apply {
        moveTo(cx, cy - h / 2f); quadraticTo(cx + w * .75f, cy, cx, cy + h / 2f); quadraticTo(cx - w * .75f, cy, cx, cy - h / 2f); close()
    }
    soft(path, color, cy - h / 2f, cy + h / 2f)
}

private fun DrawScope.daisy(cx: Float, cy: Float, k: Float, t: Float = 0f) = rotate(6f * wave(t, 1.1f, cx), Offset(cx, cy)) {
    for (i in 0 until 8) rotate(i * 45f, Offset(cx, cy)) {
        drawOval(Brush.verticalGradient(listOf(Color.White, Color(0xFFF1EEF8)), cy - 9.5f * k, cy - 1.5f * k),
            Offset(cx - 2.8f * k, cy - 9.8f * k), Size(5.6f * k, 8.4f * k))
    }
    ball(cx, cy, 3.6f * k, Color(0xFFF6C23C))
}

/** Headphones over the dome; the left cup shows a waveform that follows the voice, resting at a low line. */
private fun DrawScope.headphones(band: Color, cup: Color, face: Color, bars: Color, p: CompanionPose) {
    drawArc(Brush.verticalGradient(listOf(band.lift(.25f), band), 18f, 50f), 192f, 156f, false, Offset(15f, 18f), Size(70f, 64f),
        style = Stroke(5.2f, cap = StrokeCap.Round))
    for (side in listOf(-1f, 1f)) {
        val cx = 50f + side * 32f
        softRect(cx - 8.5f, 41f, cx + 8.5f, 69f, 8f, cup)
        drawRoundRect(Brush.verticalGradient(listOf(face.lift(.12f), face), 45f, 65f), Offset(cx - 5.4f, 45f), Size(10.8f, 20f), CornerRadius(5.4f))
    }
    val cx = 18f
    for (i in 0..3) {
        val amp = .2f + .8f * p.glow * (.55f + .45f * wave(p.t, 10f, i * 1.7f))
        val h = 3f + 9f * amp * (if (i == 1 || i == 2) 1f else .62f)
        val x = cx - 3.3f + i * 2.2f
        drawLine(bars, Offset(x, 55f - h / 2f), Offset(x, 55f + h / 2f), 1.5f, StrokeCap.Round)
    }
}

/** A dark glass visor across the face, for the screen companions. */
private fun DrawScope.visor(l: Float, t: Float, r: Float, b: Float) {
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2A2E5C), Color(0xFF14163A)), t, b), Offset(l, t), Size(r - l, b - t), CornerRadius(10f))
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .16f), Color.Transparent), t, t + (b - t) * .55f),
        Offset(l + 3f, t + 2f), Size(r - l - 6f, (b - t) * .4f), CornerRadius(7f))
}

/** A terminal prompt; the cursor blinks, faster while thinking, stretches with the voice and dims at rest. */
private fun DrawScope.prompt(cx: Float, cy: Float, k: Float, p: CompanionPose) {
    val color = Cyan.copy(alpha = 1f - .6f * p.sleep)
    val dy = -2f * p.think * max(0f, wave(p.t, 9f))
    drawPath(Path().apply { moveTo(cx - 9f * k, cy - 5f * k + dy); lineTo(cx - 3f * k, cy + dy); lineTo(cx - 9f * k, cy + 5f * k + dy) },
        color, style = Stroke(2.8f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val w = (8f + 4f * p.talk) * k
    if (p.sleep < .5f && (p.talk > .05f || wave(p.t, if (p.think > .5f) 7f else 3.4f) > -.25f))
        drawLine(color, Offset(cx + 1f * k, cy + 5f * k), Offset(cx + 1f * k + w, cy + 5f * k), 2.8f * k, StrokeCap.Round)
}

private fun DrawScope.knobs(base: Color) {
    softRect(13.5f, 47f, 21f, 63f, 3.5f, base.sink(.12f))
    softRect(79f, 47f, 86.5f, 63f, 3.5f, base.sink(.12f))
}

private fun DrawScope.wing(side: Float, flap: Float, tint: Color) {
    val x0 = 50f + side * 27f
    val path = Path().apply {
        moveTo(x0, 52f)
        cubicTo(x0 + side * 9f, 36f, x0 + side * 21f, 35f, x0 + side * 23f, 42f)
        cubicTo(x0 + side * 24f, 47f, x0 + side * 20f, 50f, x0 + side * 18f, 52f)
        cubicTo(x0 + side * 18f, 57f, x0 + side * 13f, 61f, x0 + side * 8f, 61f)
        cubicTo(x0 + side * 3f, 62f, x0, 60f, x0, 57f)
        close()
    }
    rotate(side * flap, Offset(x0, 56f)) { soft(path, tint, 35f, 62f) }
}

private fun DrawScope.ring(back: Boolean, cx: Float, cy: Float, rx: Float, ry: Float, tilt: Float, color: Color, width: Float = 3f) =
    rotate(tilt, Offset(cx, cy)) {
        drawArc(Brush.horizontalGradient(listOf(color.lift(.3f), color, color.lift(.2f)), cx - rx, cx + rx),
            if (back) 180f else 0f, 180f, false, Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f), style = Stroke(width, cap = StrokeCap.Round))
    }

private fun DrawScope.beret(cx: Float, cy: Float, color: Color, tilt: Float) = rotate(tilt, Offset(cx, cy)) {
    ball(cx - 2f, cy - 8.5f, 2.8f, color.sink(.08f))
    soft(Path().apply { addOval(Rect(cx - 25f, cy - 8f, cx + 25f, cy + 8f)) }, color, cy - 8f, cy + 8f)
}

private fun DrawScope.palette(cx: Float, cy: Float, flip: Float) {
    val path = Path().apply {
        moveTo(cx - 13f * flip, cy)
        cubicTo(cx - 13f * flip, cy - 10f, cx + 12f * flip, cy - 11f, cx + 13f * flip, cy - 2f)
        cubicTo(cx + 14f * flip, cy + 5f, cx + 6f * flip, cy + 4f, cx + 4f * flip, cy + 7.5f)
        cubicTo(cx + 2f * flip, cy + 11f, cx - 13f * flip, cy + 9.5f, cx - 13f * flip, cy)
        close()
    }
    soft(path, Color(0xFFF7EEE2), cy - 10f, cy + 10f)
    listOf(Color(0xFFFF6B7A) to (-7.5f to -3f), Color(0xFFFFC94D) to (-1.5f to -6f), Color(0xFF5DD39E) to (5f to -4.5f),
        Color(0xFF5B8CFF) to (-6.5f to 3.5f)).forEach { (color, at) -> ball(cx + at.first * flip, cy + at.second, 2.3f, color) }
}

private fun DrawScope.brush(x: Float, y: Float, angle: Float, tip: Color) = rotate(angle, Offset(x, y)) {
    drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFFB4825A), Color(0xFF8E6040)), x - 1.6f, x + 1.6f), Offset(x - 1.6f, y - 12f), Size(3.2f, 21f), CornerRadius(1.6f))
    drawRoundRect(Color(0xFFD3D7E2), Offset(x - 2f, y - 15f), Size(4f, 4f), CornerRadius(1f))
    drawPath(Path().apply { moveTo(x - 2.1f, y - 15f); quadraticTo(x - 1f, y - 22f, x, y - 23.5f); quadraticTo(x + 1f, y - 22f, x + 2.1f, y - 15f); close() }, tip)
}

private fun DrawScope.zzz(x: Float, y: Float, color: Color, t: Float) {
    for (i in 0..2) {
        val k = 3f + i * 1.5f
        val rise = (t * .3f + i / 3f) % 1f
        val px = x + i * 5.5f + 1.5f * wave(t, 1.3f, i.toFloat())
        val py = y - i * 5.5f - rise * 3f
        drawPath(Path().apply { moveTo(px, py); lineTo(px + k, py); lineTo(px, py + k); lineTo(px + k, py + k) },
            color.copy(alpha = color.alpha * (1f - abs(rise - .5f) * 1.6f).coerceIn(0f, 1f)),
            style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Short "noticing" strokes beside the head; they pulse gently. */
private fun DrawScope.notice(cx: Float, cy: Float, color: Color, t: Float) {
    val k = 1f + .12f * wave(t, 3f)
    for (i in -1..1) {
        val a = (-60f + i * 30f) * PI.toFloat() / 180f
        drawLine(color, Offset(cx + cos(a) * 3f * k, cy + sin(a) * 3f * k), Offset(cx + cos(a) * 7.5f * k, cy + sin(a) * 7.5f * k), 2f, StrokeCap.Round)
    }
}

/** The part of the dome above [y], grown by [grow], for hats and helmets that follow the head exactly. */
private fun cap(stretch: Float, y: Float, grow: Float = 2f): Path =
    (stretch * 32f).roundToInt().let { k -> caps.getOrPut(Triple(k, y, grow)) { buildCap(k / 32f, y, grow) } }

private fun buildCap(stretch: Float, y: Float, grow: Float): Path {
    val top = 17.25f - 5f * stretch - grow
    val shoulder = 53.5f - 1.2f * stretch
    // The dome's cubic is symmetric: find where it crosses y, then trace the arc between the crossings and close along y.
    fun yAt(u: Float) = shoulder * ((1 - u) * (1 - u) * (1 - u) + u * u * u) + top * 3f * u * (1 - u)
    fun xAt(u: Float) = (L - grow) * ((1 - u) * (1 - u) * (1 - u) + 3f * u * (1 - u) * (1 - u)) + (R + grow) * (3f * u * u * (1 - u) + u * u * u)
    var lo = 0f; var hi = .5f
    if (yAt(0f) > y) repeat(14) { val mid = (lo + hi) / 2f; if (yAt(mid) > y) lo = mid else hi = mid } else hi = 0f
    val start = hi
    return Path().apply {
        moveTo(xAt(start), y)
        val steps = 36
        for (i in 0..steps) { val u = start + (1f - 2f * start) * i / steps; lineTo(xAt(u), minOf(yAt(u), y)) }
        close()
    }
}

// ------------------------------------------------------------------ the companions

private fun DrawScope.character(c: VoiceCompanion, p: CompanionPose) {
    val body = c.body
    val accent = c.accent
    val t = p.t
    val st = p.think
    when (c) {
        VoiceCompanion.Halo -> {
            val flap = 5f * wave(t, 2.2f) + 8f * p.glow
            wing(-1f, flap, Color.White); wing(1f, flap, Color.White)
            botBody(body, st)
            face(p, Eyes.Happy, blush = true)
            val hy = 15f + 1.4f * wave(t, 1.5f) - 3f * st
            drawOval(Brush.radialGradient(listOf(accent.copy(alpha = .28f + .25f * p.glow), accent.copy(alpha = 0f)), Offset(50f, hy + 4f), 22f),
                Offset(28f, hy - 5f), Size(44f, 18f))
            drawOval(Brush.horizontalGradient(listOf(accent.lift(.45f), accent, accent.sink(.06f), accent.lift(.35f)), 34f, 66f),
                Offset(34f, hy), Size(32f, 8.5f), style = Stroke(3.4f))
            sparkle(83f, 22f, 4.6f, accent.lift(.35f), t)
            sparkle(16f, 30f, 2.8f, accent.lift(.45f), t, 2f)
        }
        VoiceCompanion.Pebble -> {
            botBody(body, st)
            for ((x, y, r) in listOf(Triple(68f, 74f, 2f), Triple(30f, 70f, 1.4f), Triple(62f, 40f, 1.2f)))
                drawCircle(body.sink(.14f).copy(alpha = .35f), r, Offset(x, y))
            soft(blob(Triple(32f, 30f, 7f), Triple(41f, 26f, 8f), Triple(51f, 26.5f, 6f)), accent, 18f, 36f)
            leaf(54f, 18f, 6f, 11f, 30f + 6f * wave(t, 1.6f), accent.lift(.1f))
            face(p, Eyes.Open)
            drawLine(Color(0xFF9A6A47), Offset(78f, 44f), Offset(76f, 68f), 2.6f, StrokeCap.Round)
            softRect(66f, 64f, 86f, 81f, 5f, Color(0xFFBC875F))
            softRect(66f, 64f, 86f, 71f, 4f, Color(0xFFA6734F))
            ball(76f, 70.5f, 1.3f, Color(0xFFEFCB86))
            notice(82f, 24f, Color(0xFFBFC5D6), t)
        }
        VoiceCompanion.Bloom -> {
            botBody(body, st)
            leaf(37f, 27f, 9f, 17f, -55f + 4f * wave(t, 1.4f), Color(0xFF54B257))
            leaf(63f, 27f, 9f, 17f, 55f - 4f * wave(t, 1.4f), Color(0xFF54B257))
            leaf(44f, 22f, 7f, 14f, -20f, Color(0xFF6AC566)); leaf(57f, 21f, 7f, 14f, 22f, Color(0xFF6AC566))
            daisy(50f, 20f - 4f * st, 1f, t)
            daisy(75f, 38f, .55f, t)
            face(p, Eyes.Happy, blush = true)
        }
        VoiceCompanion.Echo -> {
            botBody(body, st)
            face(p, Eyes.Content)
            headphones(accent.sink(.28f), accent, Color(0xFF2B2F7C), Color(0xFFA3DDFF), p)
            for (i in 0..1) {
                val r = 6f + i * 5f + 2.5f * p.glow
                drawArc(accent.lift(.4f).copy(alpha = .8f - i * .32f), -62f, 62f, false, Offset(86f - r, 26f - r), Size(r * 2f, r * 2f),
                    style = Stroke(2f, cap = StrokeCap.Round))
            }
        }
        VoiceCompanion.Scout -> {
            softRect(78f, 52f, 90f, 78f, 5f, Color(0xFF8F8EA2))
            botBody(body, st)
            face(p, Eyes.Wink)
            val hy = -3f * st
            soft(Path().apply { addOval(Rect(12f, 27f + hy, 88f, 37f + hy)) }, accent, 27f + hy, 37f + hy)
            softRect(28f, 10f + hy, 72f, 33f + hy, 13f, accent)
            drawRoundRect(Color(0xFF7E5738), Offset(28.5f, 25.5f + hy), Size(43f, 4.5f), CornerRadius(1.5f))
            ball(62f, 19f + hy, 4.6f, Color(0xFFE8EEF8))
            rotate(25f * wave(t, .8f), Offset(62f, 19f + hy)) {
                drawLine(Color(0xFFE5484D), Offset(62f, 19f + hy), Offset(62f, 15.5f + hy), 1.4f, StrokeCap.Round)
            }
            rotate(-12f, Offset(25f, 76f)) {
                softRect(15f, 68f, 35f, 85f, 2.5f, Color(0xFFF6EEDB))
                drawLine(Color(0xFFDCCFB2), Offset(21.5f, 68.5f), Offset(21.5f, 84.5f), 1f)
                drawLine(Color(0xFFDCCFB2), Offset(28.5f, 68.5f), Offset(28.5f, 84.5f), 1f)
                ball(25f, 75f, 1.9f, Color(0xFFE5484D))
            }
            notice(84f, 26f, accent.lift(.25f), t)
        }
        VoiceCompanion.Glint -> {
            botBody(body, st)
            clipPath(botPath(st)) {
                rotate(-28f, Offset(50f, 55f)) {
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .28f), Color.Transparent), 52f, 66f), Offset(52f, 0f), Size(14f, 120f))
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = .3f), Color.Transparent), 68f, 76f), Offset(68f, 0f), Size(8f, 120f))
                }
                drawOval(Brush.radialGradient(listOf(accent.copy(alpha = .45f), Color.Transparent), Offset(70f, 78f), 24f), Offset(46f, 56f), Size(48f, 40f))
            }
            for ((x, h, a) in listOf(Triple(30f, 17f, -22f), Triple(37f, 12f, 4f), Triple(25f, 9f, -48f))) rotate(a + 3f * wave(t, 1.2f, x), Offset(x, 30f)) {
                val shard = Path().apply {
                    moveTo(x, 30f - h); quadraticTo(x + 4f, 30f - h * .5f, x + 3.4f, 30f - h * .3f)
                    quadraticTo(x + 1.5f, 31f, x, 31f); quadraticTo(x - 1.5f, 31f, x - 3.4f, 30f - h * .3f)
                    quadraticTo(x - 4f, 30f - h * .5f, x, 30f - h); close()
                }
                drawPath(shard, Brush.verticalGradient(listOf(Color.White, accent.lift(.15f)), 30f - h, 31f))
            }
            face(p, Eyes.Open)
            sparkle(80f, 26f, 4.4f, Color.White, t)
            sparkle(86f, 40f, 2.4f, accent.lift(.4f), t, 1.6f)
        }
        VoiceCompanion.Mellow -> {
            botBody(body, st)
            face(p, Eyes.Content, color = Color(0xFF1C1848))
            val hat = Path().apply {
                addPath(cap(st, 40f))
                addPath(Path().apply { moveTo(56f, 14f); quadraticTo(78f, 14f, 88f, 33f); quadraticTo(76f, 26f, 66f, 30f); close() })
            }
            soft(hat, accent, 12f, 40f)
            translate(0f, -3f * st) { drawPath(crescent(38f, 27f, 4f), Color(0xFFF5D883)) }
            softRect(17f, 36f, 83f, 43.5f, 3.75f, Color(0xFFD6D0F7))
            ball(88.5f, 35f + 1.5f * wave(t, 2f), 4.6f, Color(0xFFEDEAFF))
            soft(blob(Triple(33f, 79f, 8.5f), Triple(50f, 76f, 10.5f), Triple(67f, 79f, 8.5f), Triple(50f, 83f, 8f)), Color(0xFFE0DCFB), 65f, 91f)
            zzz(76f, 14f, Color(0xFFD6D0F7), t)
        }
        VoiceCompanion.Coco -> {
            botBody(body, st)
            face(p, Eyes.Happy, blush = true)
            val hat = cap(st, 42f)
            soft(hat, Color(0xFFE9AB7C), 14f, 42f)
            clipPath(hat) {
                for (x in listOf(30f, 38f, 46f, 54f, 62f, 70f)) drawLine(Color(0xFFCF8C5E).copy(alpha = .35f), Offset(x, 14f), Offset(x, 42f), 1.8f, StrokeCap.Round)
            }
            softRect(17f, 37f, 83f, 45f, 4f, Color(0xFFD99A6B))
            ball(50f, 13f - 4f * st, 5.6f, Color(0xFFF5DCC4))
            softRect(57f, 66f, 75f, 84f, 3.5f, Color(0xFFFFFAF2))
            drawArc(Color(0xFFEDE4D6), -90f, 180f, false, Offset(71.5f, 70f), Size(8f, 9f), style = Stroke(2.4f))
            drawPath(Path().apply { moveTo(66f, 78.5f); cubicTo(62.5f, 75f, 64.5f, 72.2f, 66f, 74.3f); cubicTo(67.5f, 72.2f, 69.5f, 75f, 66f, 78.5f) }, Color(0xFFEB6F82))
            for (i in 0..1) {
                val x = 63f + i * 5f
                val rise = (t * .45f + i * .5f) % 1f
                drawPath(Path().apply { moveTo(x, 63f - rise * 4f); cubicTo(x - 2.6f, 59f - rise * 4f, x + 2.6f, 56f - rise * 4f, x, 52f - rise * 4f) },
                    Color(0xFFC2B8AE).copy(alpha = .75f * (1f - rise)), style = Stroke(1.6f, cap = StrokeCap.Round))
            }
        }
        VoiceCompanion.Piko -> {
            val sway = 6f * wave(t, 1.6f)
            rotate(sway, Offset(50f, 27f)) {
                drawLine(body.sink(.2f), Offset(50f, 27f - 4f * st), Offset(50f, 15f - 4f * st), 2.2f, StrokeCap.Round)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .4f + .4f * p.glow), Color.Transparent), Offset(50f, 13f - 4f * st), 8f), 8f, Offset(50f, 13f - 4f * st))
                ball(50f, 13f - 4f * st, 3.8f, accent)
            }
            knobs(body)
            botBody(body, st)
            visor(27f, 42f, 73f, 69f)
            prompt(50f, 55.5f, 1f, p)
            rotate(28f + 6f * wave(t, 1.3f), Offset(84f, 74f)) {
                drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFFC0C6DA), Color(0xFF9DA4BC)), 82f, 86f), Offset(82.2f, 68f), Size(3.6f, 17f), CornerRadius(1.8f))
                ball(84f, 66f, 4.6f, Color(0xFFC7CDE0))
                drawRoundRect(body.lift(.2f), Offset(82.6f, 60.5f), Size(2.8f, 5f), CornerRadius(1f))
            }
            notice(82f, 26f, accent, t)
        }
        VoiceCompanion.Haven -> {
            val flutter = 2f * wave(t, 1.8f)
            soft(Path().apply {
                moveTo(26f, 42f); lineTo(74f, 42f); quadraticTo(86f + flutter, 64f, 89f + flutter, 89f)
                quadraticTo(50f, 94f, 11f - flutter, 89f); quadraticTo(14f - flutter, 64f, 26f, 42f); close()
            }, accent.sink(.08f), 42f, 92f)
            botBody(body, st)
            face(p, Eyes.Open)
            soft(shield(50f, 77f, 12f, 13f), accent, 70f, 84f)
            lock(50f, 77.5f, .7f)
            sparkle(82f, 26f, 4.6f, Color(0xFFEDEAFF), t)
        }
        VoiceCompanion.Vault -> {
            botBody(body, st)
            face(p, Eyes.Open)
            val sy = 72f + 1.2f * wave(t, 1.4f)
            soft(shield(30f, sy, 27f, 30f), Color(0xFFE9EBF7), sy - 15f, sy + 15f)
            soft(shield(30f, sy, 22f, 25f), accent, sy - 12.5f, sy + 12.5f)
            lock(30f, sy + .5f, 1.15f)
            notice(82f, 25f, Gold, t)
        }
        VoiceCompanion.Syntax -> {
            knobs(body)
            botBody(body, st)
            visor(25f, 39f, 75f, 71f)
            prompt(50f, 55f, 1.3f, p)
            sparkle(82f, 25f, 3.6f, accent.lift(.3f), t)
        }
        VoiceCompanion.Orbit -> {
            val theta = t * .9f
            val mx = 50f + 41f * cos(theta)
            val my = 62f + 11f * sin(theta)
            drawOval(Brush.radialGradient(listOf(accent.copy(alpha = .4f + .3f * p.glow), Color.Transparent), Offset(50f, 92f), 16f), Offset(34f, 88f), Size(32f, 7f))
            ring(true, 50f, 62f, 42f, 11f, -12f, accent.lift(.15f))
            if (sin(theta) < 0) ball(mx, my, 4f, Color(0xFFE8ECFF))
            botBody(body, st)
            face(p, Eyes.Open)
            ring(false, 50f, 62f, 42f, 11f, -12f, accent.lift(.15f))
            if (sin(theta) >= 0) ball(mx, my, 4f, Color(0xFFE8ECFF))
            sparkle(80f, 20f, 5f, Color.White, t)
            sparkle(18f, 28f, 2.6f, accent.lift(.4f), t, 2.4f)
        }
        VoiceCompanion.Pulse -> {
            knobs(body)
            botBody(body, st)
            visor(25f, 42f, 75f, 68f)
            val color = accent.copy(alpha = 1f - .55f * p.sleep)
            val amp = (1f - p.sleep) * (4f + 8f * max(p.glow, p.talk))
            val spike = 31f + ((t * (12f + 10f * st)) % 38f)
            drawPath(Path().apply {
                moveTo(29f, 55f); lineTo(spike - 5f, 55f); lineTo(spike - 2.5f, 55f - amp * .4f); lineTo(spike, 55f + amp * .6f)
                lineTo(spike + 2.5f, 55f - amp); lineTo(spike + 5f, 55f); lineTo(71f, 55f)
            }, color, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            for (i in 0..2) {
                val on = .45f + .55f * ((wave(t, 2.5f, -i * .9f) + 1f) / 2f)
                drawRoundRect(accent.copy(alpha = on), Offset(78f + i * 4.2f, 22f - i * 4f), Size(2.8f, 6f + i * 4f), CornerRadius(1.4f))
            }
        }
        VoiceCompanion.Quill -> {
            botBody(body, st)
            face(p, Eyes.Open)
            rotate(-8f, Offset(27f, 76f)) {
                softRect(14f, 64f, 40f, 88f, 3f, Color(0xFFFCF6E8))
                for (y in listOf(72f, 77f, 82f)) drawLine(Color(0xFFBCC4E2), Offset(18.5f, y), Offset(35.5f, y), 1.4f, StrokeCap.Round)
                for (x in listOf(19f, 25f, 31f, 37f)) ball(x - 1f, 64.5f, 1.4f, Color(0xFF858EAE))
            }
            rotate(30f + 5f * wave(t, 1.7f), Offset(77f, 66f)) {
                softRect(74f, 46f, 80f, 79f, 3f, accent)
                drawRoundRect(Color(0xFFDFE2F0), Offset(74f, 71f), Size(6f, 3f))
                drawPath(Path().apply { moveTo(74.2f, 79f); quadraticTo(76f, 85f, 77f, 87f); quadraticTo(78f, 85f, 79.8f, 79f); close() }, Color(0xFF2C2C46))
            }
            notice(82f, 24f, Gold, t)
        }
        VoiceCompanion.Frame -> {
            knobs(body)
            botBody(body, st)
            val l = 24f; val top = 39f; val r = 76f; val b = 72f
            val screen = Path().apply { addRoundRect(RoundRect(l, top, r, b, CornerRadius(10f))) }
            drawPath(screen, Brush.verticalGradient(listOf(Color(0xFF323D8C), Color(0xFF6B76DB)), top, b))
            clipPath(screen) {
                val sunY = 50f - 1.5f * wave(t, .9f)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .5f), Color.Transparent), Offset(64f, sunY), 9f), 9f, Offset(64f, sunY))
                ball(64f, sunY, 4.6f + 1f * p.glow, accent.copy(alpha = 1f - .45f * p.sleep))
                drawPath(Path().apply { moveTo(l, b); lineTo(40f, 55f); lineTo(52f, 65f); lineTo(60f, 58f); lineTo(r, b); close() },
                    Brush.verticalGradient(listOf(Color(0xFFB9A2FF), Color(0xFF8070E0)), 55f, b))
                drawPath(Path().apply { moveTo(l, b); lineTo(34f, 63f); lineTo(47f, b); close() }, Color(0xFFF194C4).copy(alpha = .85f))
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .14f), Color.Transparent), top, top + 14f), Offset(l, top), Size(r - l, 14f))
            }
            val k = 5f
            for (corner in listOf(floatArrayOf(28.5f, 43.5f, 1f, 1f), floatArrayOf(71.5f, 43.5f, -1f, 1f), floatArrayOf(28.5f, 67.5f, 1f, -1f), floatArrayOf(71.5f, 67.5f, -1f, -1f))) {
                val x = corner[0]; val y = corner[1]; val sx = corner[2]; val sy = corner[3]
                drawPath(Path().apply { moveTo(x, y + sy * k); lineTo(x, y); lineTo(x + sx * k, y) }, Color.White.copy(alpha = .9f),
                    style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        VoiceCompanion.Nova -> {
            botBody(body, st)
            face(p, Eyes.Happy)
            headphones(Color(0xFF2F3274), Color(0xFF3E4394), accent, Color(0xFFE6F3FF), p)
            sparkle(84f, 20f, 5f, Gold, t)
            sparkle(91f, 31f, 3f, Gold, t, 1.4f)
        }
        VoiceCompanion.Shell -> {
            botBody(body, st)
            val dome = cap(st, 50f, 3f)
            drawPath(dome, Brush.verticalGradient(listOf(Color(0xFFD2DDFF).copy(alpha = .95f), body.lift(.15f).copy(alpha = .9f)), 12f, 50f))
            clipPath(dome) {
                val hex = Color.White.copy(alpha = .32f)
                for (row in 0..3) for (col in -1..6) {
                    val cx = 14f + col * 12f + (if (row % 2 == 1) 6f else 0f)
                    val cy = 18f + row * 10.4f
                    drawPath(Path().apply {
                        for (i in 0 until 6) {
                            val a = (i * 60f + 30f) * PI.toFloat() / 180f
                            val x = cx + cos(a) * 6f; val y = cy + sin(a) * 6f
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }, hex, style = Stroke(1.3f, join = StrokeJoin.Round))
                }
                val sweep = ((t * .25f) % 1.6f) * 100f - 30f
                rotate(-25f, Offset(50f, 30f)) {
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .45f), Color.Transparent), sweep, sweep + 14f), Offset(sweep, 0f), Size(14f, 60f))
                }
            }
            visor(30f, 44f, 70f, 67f)
            face(p, Eyes.Open, color = accent, gap = 9f)
            soft(shield(72f, 77f, 11f, 12.5f), Color(0xFF3A4EBE), 71f, 83f)
            drawPath(Path().apply { moveTo(69.6f, 77f); lineTo(71.6f, 79f); lineTo(74.8f, 75.2f) }, Color.White, style = Stroke(1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        VoiceCompanion.Still -> {
            botBody(body, st)
            face(p, Eyes.Content, cx = 42f, gap = 10f)
            val drape = 1.2f * wave(t, 1f)
            val blanket = Path().apply {
                moveTo(54f, 54f + drape); cubicTo(66f, 50f, 82f, 52f, 88f, 62f); quadraticTo(91f, 78f, 86f, 89f)
                lineTo(52f, 89f); cubicTo(58f, 78f, 48f, 64f, 54f, 54f + drape); close()
            }
            soft(blanket, accent, 50f, 89f)
            clipPath(blanket) {
                for ((x, y) in listOf(64f to 64f, 76f to 71f, 68f to 81f, 82f to 62f)) sparkle(x, y, 2f, Color(0xFFECE8FF), t, x)
                drawPath(crescent(80f, 81f, 4f), Color(0xFFF5D883))
            }
            zzz(64f, 24f, accent.lift(.4f), t)
        }
        VoiceCompanion.Mode -> {
            botBody(body, st)
            face(p, Eyes.Open)
            beret(47f, 27f - 4f * st, accent, -10f + 2f * wave(t, 1.2f))
            brush(86f, 62f, 14f + 4f * wave(t, 1.8f), Color(0xFFE85D9A))
            palette(72f, 79f, 1f)
            sparkle(84f, 22f, 4f, Color.White, t)
        }
        VoiceCompanion.Drift -> {
            val float = 1.5f * wave(t, 1.2f)
            soft(blob(Triple(10f, 70f + float, 5f), Triple(16f, 68f + float, 6.5f), Triple(22f, 71f + float, 5f)), body.lift(.2f), 61f, 77f)
            botBody(body, st)
            soft(blob(Triple(26f, 84f, 8f), Triple(38f, 87f, 9f), Triple(50f, 86f, 9.5f), Triple(62f, 87f, 9f), Triple(74f, 84f, 8f)), body.lift(.35f), 75f, 96f)
            face(p, Eyes.Open, blush = true)
            soft(blob(Triple(84f, 34f - float, 4.5f), Triple(89f, 32f - float, 5.5f), Triple(94f, 35f - float, 4f)), body.lift(.25f), 26f, 40f)
            sparkle(78f, 18f, 4f, Color.White, t)
        }
        VoiceCompanion.Neko -> {
            val swish = 10f * wave(t, 1.5f)
            rotate(swish, Offset(74f, 82f)) {
                drawPath(Path().apply { moveTo(72f, 82f); cubicTo(92f, 82f, 95f, 62f, 86f, 54f) },
                    Brush.verticalGradient(listOf(body.sink(.04f), body.sink(.14f)), 54f, 84f), style = Stroke(6.5f, cap = StrokeCap.Round))
            }
            val twitch = 4f * (max(0f, wave(t, 3.1f) - .7f) / .3f)
            for (side in listOf(-1f, 1f)) rotate(side * twitch, Offset(50f + side * 20f, 36f)) {
                val ear = Path().apply { moveTo(50f + side * 29f, 42f); lineTo(50f + side * 25f, 15f - 3f * st); lineTo(50f + side * 9f, 30f); close() }
                drawPath(ear, body.lift(.12f))
                drawPath(ear, body.lift(.12f), style = Stroke(5f, join = StrokeJoin.Round))
                drawPath(Path().apply { moveTo(50f + side * 24.5f, 34f); lineTo(50f + side * 24f, 22f - 3f * st); lineTo(50f + side * 15f, 30f); close() },
                    Blush.copy(alpha = .55f), style = Stroke(2.5f, join = StrokeJoin.Round))
            }
            botBody(body, st)
            face(p, Eyes.Happy, blush = true)
            drawPath(Path().apply { moveTo(48.4f, 62.2f); lineTo(51.6f, 62.2f); lineTo(50f, 64.2f); close() }, Blush, style = Stroke(1.2f, join = StrokeJoin.Round))
            for (side in listOf(-1f, 1f)) for (i in -1..1)
                drawLine(Color.White.copy(alpha = .85f), Offset(50f + side * 22f, 63f + i * 2.6f), Offset(50f + side * 31f, 62f + i * 4f), 1.2f, StrokeCap.Round)
            softRect(22f, 74f, 78f, 79.5f, 2.75f, accent)
            rotate(7f * wave(t, 4f), Offset(50f, 79f)) {
                ball(50f, 82.5f, 4.4f, Gold)
                drawLine(Color(0xFF9C7621), Offset(48.2f, 84f), Offset(51.8f, 84f), 1.1f, StrokeCap.Round)
            }
            notice(84f, 24f, body.sink(.08f), t)
        }
        VoiceCompanion.Terra -> {
            botBody(body, st)
            val greens = listOf(Color(0xFF41A04B), Color(0xFF5ABB5C), Color(0xFF82D673))
            for (i in 0..8) {
                val a = -80f + i * 20f
                val rad = a * PI.toFloat() / 180f
                leaf(50f + sin(rad) * 23f, 32f - cos(rad) * 7f - 3f * st, 10f, 19f, a + 3f * wave(t, 1.3f, i.toFloat()), greens[i % 3])
            }
            for (i in 0..4) leaf(36f + i * 7f, 24f + (if (i % 2 == 0) 0f else -3f) - 3f * st, 9f, 15f, -30f + i * 15f, greens[(i + 1) % 3])
            daisy(36f, 22f - 3f * st, .42f, t); daisy(63f, 19f - 3f * st, .48f, t)
            face(p, Eyes.Open)
            for (side in listOf(-1f, 1f)) {
                val cx = 50f + side * 18f
                for ((ox, oy) in listOf(0f to -1.7f, 1.7f to 0f, 0f to 1.7f, -1.7f to 0f)) drawCircle(Color(0xFFBDF2A8), 1.4f, Offset(cx + ox, 66f + oy))
            }
            for (i in 0..2) {
                val glow = .5f + .5f * wave(t, 2f, i * 2.1f)
                val at = Offset(14f + i * 36f, 26f + (i % 2) * 42f + 2f * wave(t, 1.1f, i.toFloat()))
                drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .6f * glow), Color.Transparent), at, 4f), 4f, at)
                drawCircle(Gold.lift(.4f).copy(alpha = glow), 1.2f, at)
            }
        }
        VoiceCompanion.Luna -> {
            val mf = 1.5f * wave(t, .8f)
            translate(0f, mf) { drawPath(crescent(70f, 26f, 18f), Brush.radialGradient(listOf(accent.lift(.45f), accent), Offset(64f, 24f), 20f)) }
            botBody(body, st)
            listOf(30f to 44f, 40f to 75f, 68f to 46f, 28f to 66f, 72f to 68f, 58f to 38f).forEachIndexed { i, at ->
                drawCircle(Color.White.copy(alpha = .45f + .45f * ((wave(t, 1.7f, i * 1.3f) + 1f) / 2f)), 1f, Offset(at.first, at.second))
            }
            face(p, Eyes.Content, color = Color(0xFFEDEAFF))
            softStar(58f, 78f, 4.4f, accent)
            soft(blob(Triple(24f, 87f, 6.5f), Triple(34f, 86f, 7.5f), Triple(66f, 86.5f, 7.5f), Triple(76f, 87f, 6f)), Color(0xFFD0CBF4), 78f, 94f)
            sparkle(24f, 20f, 3.6f, Color.White, t)
            sparkle(90f, 56f, 2.6f, Color.White, t, 2f)
        }
        VoiceCompanion.Muse -> {
            palette(23f, 79f, -1f)
            botBody(body, st)
            face(p, Eyes.Open, blush = true)
            beret(53f, 27f - 4f * st, accent, 10f - 2f * wave(t, 1.2f))
            softStar(65f, 22f - 4f * st, 3f, Gold)
            brush(85f, 52f, 22f + 8f * wave(t, 2.4f), Color(0xFFA77BF0))
            notice(88f, 22f, accent.lift(.25f), t)
        }
        VoiceCompanion.Sprig -> {
            botBody(body, st)
            val sway = 7f * wave(t, 1.6f)
            val top = 27f - 4f * st
            rotate(sway, Offset(50f, top)) {
                drawLine(accent.sink(.12f), Offset(50f, top + 1f), Offset(50f, top - 11f), 2.4f, StrokeCap.Round)
                leaf(43f, top - 13f, 8f, 14f, -58f, accent)
                leaf(57f, top - 15f, 8f, 14f, 58f, accent.lift(.12f))
                val drop = (t * .4f) % 1f
                val x = 63.5f
                val y = top - 22f + drop * 2f
                drawPath(Path().apply { moveTo(x, y); quadraticTo(x + 3.2f, y + 5f, x, y + 6.5f); quadraticTo(x - 3.2f, y + 5f, x, y); close() },
                    Brush.verticalGradient(listOf(Color(0xFFD4F0FF), Color(0xFF8ED2FF)), y, y + 6.5f))
            }
            face(p, Eyes.Happy, blush = true)
            notice(16f, 34f, accent.lift(.2f), t)
        }
        VoiceCompanion.Puff -> {
            ring(true, 50f, 64f, 40f, 9f, -10f, Color.White.copy(alpha = .9f), 2.6f)
            val flap = 7f * wave(t, 2.8f)
            wing(-1f, flap, Color(0xFFF8F3FF)); wing(1f, flap, Color(0xFFF8F3FF))
            botBody(body, st)
            soft(blob(Triple(28f, 85f, 7f), Triple(40f, 87f, 8f), Triple(52f, 86.5f, 8f), Triple(64f, 87f, 8f), Triple(74f, 84.5f, 7f)), body.lift(.3f), 76f, 95f)
            face(p, Eyes.Open, blush = true)
            ring(false, 50f, 64f, 40f, 9f, -10f, Color.White.copy(alpha = .9f), 2.6f)
            rotate(10f * wave(t, 1f), Offset(82f, 21f)) { softStar(82f, 21f, 6f, accent) }
            sparkle(16f, 34f, 3f, Color.White, t)
        }
        VoiceCompanion.Spark -> {
            ring(true, 50f, 62f, 41f, 10f, -14f, accent.lift(.3f), 2.4f)
            botBody(body, st)
            face(p, Eyes.Wink, blush = true)
            ring(false, 50f, 62f, 41f, 10f, -14f, accent.lift(.3f), 2.4f)
            val sy = 19f - 4f * st
            rotate(12f * wave(t, 1.4f), Offset(50f, sy)) {
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .35f + .35f * p.glow), Color.Transparent), Offset(50f, sy), 13f), 13f, Offset(50f, sy))
                softStar(50f, sy, 8f, body.lift(.1f))
            }
            sparkle(84f, 22f, 4.6f, accent.lift(.2f), t)
            sparkle(15f, 30f, 3.2f, accent.lift(.3f), t, 1.2f)
            sparkle(88f, 52f, 2.2f, body.lift(.3f), t, 2.6f)
        }
        VoiceCompanion.Jelly -> {
            for (i in 0..4) {
                val x = 28f + i * 11f
                val path = Path().apply {
                    moveTo(x, 82f)
                    for (k in 1..3) {
                        val y = 82f + k * 5.5f
                        quadraticTo(x + 3.6f * wave(t, 2.4f, i + k * 1.3f) + (if (k % 2 == 0) 2.8f else -2.8f), y - 2.8f, x + 1.6f * wave(t, 2.4f, i + k.toFloat()), y)
                    }
                }
                drawPath(path, body.lift(.3f).copy(alpha = .8f), style = Stroke(3.4f, cap = StrokeCap.Round))
            }
            botBody(body, st, alpha = .94f)
            clipPath(botPath(st)) {
                drawOval(Brush.radialGradient(listOf(accent.copy(alpha = .45f + .3f * p.glow), Color.Transparent), Offset(50f, 62f), 22f), Offset(28f, 44f), Size(44f, 36f))
                for (i in 0..5) drawCircle(Color.White.copy(alpha = .35f), 3.6f, Offset(27f + i * 9.2f, 86f))
            }
            face(p, Eyes.Open)
            for (i in 0..2) {
                val rise = (t * .25f + i / 3f) % 1f
                val r = 1.8f + i * .9f
                val at = Offset(84f + i * 4f + 1.5f * wave(t, 2f, i.toFloat()), 44f - rise * 22f - i * 4f)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .1f), accent.lift(.4f).copy(alpha = .7f * (1f - rise))), at, r), r, at)
            }
        }
        VoiceCompanion.Luma -> {
            val shine = .6f + .4f * max(p.glow, p.talk)
            drawCircle(Brush.radialGradient(listOf(body.copy(alpha = .35f * shine), Color.Transparent), Offset(50f, 58f), 46f), 46f, Offset(50f, 58f))
            botBody(body, st)
            drawPath(botPath(st), Brush.radialGradient(listOf(Color(0xFFFFF8E0).copy(alpha = .9f * shine), Color.Transparent), Offset(50f, 60f), 26f))
            val roofY = 34f - 4f * st
            drawCircle(Gold.sink(.12f), 4.6f, Offset(50f, roofY - 21f), style = Stroke(2.2f))
            soft(Path().apply {
                moveTo(12f, roofY + 3f); quadraticTo(32f, roofY - 2f, 50f, roofY - 17f); quadraticTo(68f, roofY - 2f, 88f, roofY + 3f)
                quadraticTo(82f, roofY + 7f, 74f, roofY + 6f); lineTo(26f, roofY + 6f); quadraticTo(18f, roofY + 7f, 12f, roofY + 3f); close()
            }, accent, roofY - 17f, roofY + 7f)
            softStar(50f, roofY - 11f, 2.8f, Gold)
            softRect(24f, 83f, 76f, 90f, 3.5f, accent)
            face(p, Eyes.Open, color = Color(0xFF5B3A1E))
            val flap = 1f - .65f * abs(wave(t, 6f))
            val bx = 86f + 2f * wave(t, .9f)
            val by = 40f + 3f * wave(t, 1.3f)
            for (side in listOf(-1f, 1f)) drawOval(Gold.lift(.25f), Offset(bx + side * (1f + 3.6f * flap) - 2f * flap, by), Size(4f * flap, 5.2f))
        }
    }
}
