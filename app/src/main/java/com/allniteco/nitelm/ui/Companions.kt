package com.allniteco.nitelm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import kotlin.math.sin

internal enum class CompanionGroup(val title: String, val blurb: String) {
    Everyday("Everyday", "Friendly companions for calm, daily assistance"),
    Pro("Pro", "Focused companions for work, code, knowledge and privacy"),
    Playful("Playful", "Expressive little companions with warmth and imagination"),
}

/**
 * NiteLM Live's voice companions: cosmetic characters drawn on the device, with no effect on the model or the voice.
 * [body] is the character's main colour and [accent] the colour of its prop, which also tints Live's smoke.
 */
internal enum class VoiceCompanion(val group: CompanionGroup, val role: String, body: Long, accent: Long) {
    Halo(CompanionGroup.Everyday, "The uplifting companion", 0xFFF7F0E3, 0xFFF0BE4A),
    Pebble(CompanionGroup.Everyday, "The grounding buddy", 0xFF9CA2B2, 0xFF79B464),
    Bloom(CompanionGroup.Everyday, "The wellness friend", 0xFF8CD47E, 0xFFF7C948),
    Echo(CompanionGroup.Everyday, "The listening partner", 0xFFA7A4F4, 0xFF4D63E8),
    Scout(CompanionGroup.Everyday, "The daily explorer", 0xFFF5C35A, 0xFFC49A6C),
    Glint(CompanionGroup.Everyday, "The focus helper", 0xFFB7D9FF, 0xFFB9A8FF),
    Mellow(CompanionGroup.Everyday, "The rest companion", 0xFF7F76DA, 0xFF4A4399),
    Coco(CompanionGroup.Everyday, "The cozy companion", 0xFFF0D4B4, 0xFFD5835A),
    Piko(CompanionGroup.Everyday, "The handy assistant", 0xFFBAC4FF, 0xFF5FDDF5),
    Haven(CompanionGroup.Everyday, "The privacy guardian", 0xFFA4A2F2, 0xFF4B4FC8),
    Vault(CompanionGroup.Pro, "Your private and secure assistant", 0xFFCAC9F7, 0xFF4B58D4),
    Syntax(CompanionGroup.Pro, "The coding co-pilot", 0xFFC4C6F6, 0xFF66E0F5),
    Orbit(CompanionGroup.Pro, "The research and knowledge scout", 0xFF8C93F1, 0xFF5CC8F8),
    Pulse(CompanionGroup.Pro, "Your work and productivity partner", 0xFFCDD1F2, 0xFF3BD58F),
    Quill(CompanionGroup.Pro, "The note-taking and idea organizer", 0xFFE8E6F6, 0xFF4F48DB),
    Frame(CompanionGroup.Pro, "Your visual and design assistant", 0xFFC9CBF4, 0xFFF2B53F),
    Nova(CompanionGroup.Pro, "The focus and flow companion", 0xFFF4EADB, 0xFF5872F0),
    Shell(CompanionGroup.Pro, "A safe, controlled workspace", 0xFF7F9BF0, 0xFF5CD2F5),
    Still(CompanionGroup.Pro, "The rest and recharge companion", 0xFFBAB9F2, 0xFF5146B6),
    Mode(CompanionGroup.Pro, "The creative studio companion", 0xFFEDB9DA, 0xFF6E4FC8),
    Drift(CompanionGroup.Playful, "The calm companion", 0xFFD9DEFF, 0xFF9AA8FF),
    Neko(CompanionGroup.Playful, "The playful friend", 0xFFC7B6F5, 0xFF7350D6),
    Terra(CompanionGroup.Playful, "The sustainable guide", 0xFF6EC66C, 0xFF3E9C48),
    Luna(CompanionGroup.Playful, "The nighttime co-thinker", 0xFF5B50CC, 0xFFF4D67E),
    Muse(CompanionGroup.Playful, "The creative spark", 0xFFF5C4D2, 0xFF9C7FEA),
    Sprig(CompanionGroup.Playful, "The growing partner", 0xFF9DE38F, 0xFF56B556),
    Puff(CompanionGroup.Playful, "The whimsical drifter", 0xFFE4CAF6, 0xFFF5CF5E),
    Spark(CompanionGroup.Playful, "The idea igniter", 0xFFFFD35A, 0xFFFF9F1C),
    Jelly(CompanionGroup.Playful, "The curious explorer", 0xFF8FA3FF, 0xFF79D2FF),
    Luma(CompanionGroup.Playful, "The guiding light", 0xFF3D396C, 0xFFFFC966);

    val body = Color(body)
    val accent = Color(accent)

    companion object {
        val Default = Echo
        fun named(name: String?) = entries.firstOrNull { it.name == name } ?: Default
    }
}

/**
 * How a companion stands this frame. [bob] lifts it (units of a 100-unit box, negative is up), [squash] widens it
 * (negative stretches it upward), [blink] closes open eyes, [lookX]/[lookY] move them, [rest] closes them, [glow]
 * (0..1) brightens voice-driven details such as Echo's waveform and Luma's light, and [t] (seconds) moves props.
 */
internal data class CompanionPose(
    val bob: Float = 0f, val squash: Float = 0f, val blink: Float = 0f, val lookX: Float = 0f, val lookY: Float = 0f,
    val rest: Boolean = false, val glow: Float = 0f, val t: Float = 0f,
) {
    companion object { val Still = CompanionPose() }
}

/** A companion drawn to fit [modifier]'s size; [pose] is read while drawing, so changing it only redraws. */
@Composable
internal fun CompanionView(companion: VoiceCompanion, modifier: Modifier, pose: () -> CompanionPose = { CompanionPose.Still }) {
    val dark = LocalDarkAppearance.current
    Canvas(modifier) { drawCompanion(companion, pose(), dark) }
}

internal fun DrawScope.drawCompanion(c: VoiceCompanion, pose: CompanionPose, dark: Boolean) {
    val s = size.minDimension / 100f
    translate((size.width - 100f * s) / 2f, (size.height - 100f * s) / 2f) {
        scale(s, s, pivot = Offset.Zero) {
            // Contact shadow: smaller and fainter as the companion lifts.
            val lift = (-pose.bob).coerceIn(-4f, 8f)
            val w = 50f - lift * 1.6f
            val shadow = Color.Black.copy(alpha = (if (dark) .42f else .16f) * (1f - lift * .05f))
            drawOval(Brush.radialGradient(listOf(shadow, Color.Transparent), Offset(50f, 92f), w / 2f),
                Offset(50f - w / 2f, 88f), Size(w, 8f))
            val q = pose.squash.coerceIn(-1f, 1f) * .05f
            withTransform({ translate(0f, pose.bob); scale(1f + q, 1f - q, Offset(50f, 90f)) }) { character(c, pose) }
        }
    }
}

private val Ink = Color(0xFF221F44)
private val Night = Color(0xFF1B1E44)
private val Gold = Color(0xFFF2C14E)
private val Cyan = Color(0xFF6FE7FF)
private val Blush = Color(0xFFFF8FA8)

private fun Color.lift(f: Float) = lerp(this, Color.White, f)
private fun Color.sink(f: Float) = lerp(this, Color.Black, f)
private fun wave(t: Float, speed: Float, offset: Float = 0f) = sin(t * speed + offset)

private enum class Eyes { Dots, Happy, Content, Wink }

// ---------------------------------------------------------------- primitives (all in a 100 × 100 box)

/** A glossy rounded block: lit from above, shaded at the sides and below, with a soft specular band. */
private fun DrawScope.block(l: Float, t: Float, r: Float, b: Float, rad: Float, base: Color) {
    val w = r - l
    val h = b - t
    val at = Offset(l, t)
    val box = Size(w, h)
    val corner = CornerRadius(rad)
    drawRoundRect(Brush.verticalGradient(listOf(base.lift(.34f), base, base.sink(.18f)), t, b), at, box, corner)
    drawRoundRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .10f), Color.Transparent, Color.Transparent,
        Color.Black.copy(alpha = .13f)), l, r), at, box, corner)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .55f), Color.White.copy(alpha = 0f)), t + 2f, t + h * .42f),
        Offset(l + rad * .5f, t + 2.2f), Size(w - rad, h * .34f), CornerRadius(rad * .7f))
    drawRoundRect(Color.White.copy(alpha = .22f), at, box, corner, style = Stroke(.7f))
}

/** A glossy sphere with its highlight up and to the left. */
private fun DrawScope.ball(cx: Float, cy: Float, r: Float, base: Color) {
    drawCircle(Brush.radialGradient(listOf(base.lift(.45f), base, base.sink(.25f)), Offset(cx - r * .35f, cy - r * .4f), r * 1.5f),
        r, Offset(cx, cy))
    drawOval(Brush.verticalGradient(listOf(Color.White.copy(alpha = .5f), Color.Transparent), cy - r * .85f, cy - r * .2f),
        Offset(cx - r * .55f, cy - r * .85f), Size(r * .9f, r * .55f))
}

/** Any shape in the same glossy finish as [block]. */
private fun DrawScope.gloss(path: Path, base: Color, top: Float, bottom: Float, alpha: Float = 1f) {
    drawPath(path, Brush.verticalGradient(listOf(base.lift(.36f), base, base.sink(.18f)), top, bottom), alpha)
    val b = path.getBounds()
    clipPath(path) {
        drawOval(Brush.verticalGradient(listOf(Color.White.copy(alpha = .5f * alpha), Color.Transparent), b.top, b.top + b.height * .45f),
            Offset(b.left + b.width * .18f, b.top + 1.5f), Size(b.width * .64f, b.height * .38f))
    }
    drawPath(path, Color.White.copy(alpha = .2f * alpha), style = Stroke(.7f))
}

private fun DrawScope.feet(base: Color, y: Float = 80f, gap: Float = 12f) {
    val c = base.sink(.16f)
    drawRoundRect(c, Offset(50f - gap - 11f, y), Size(11f, 9.5f), CornerRadius(4.5f))
    drawRoundRect(c, Offset(50f + gap, y), Size(11f, 9.5f), CornerRadius(4.5f))
}

private fun DrawScope.arms(base: Color, y: Float = 58f) {
    val c = base.sink(.08f)
    drawRoundRect(c, Offset(16.5f, y), Size(8f, 13f), CornerRadius(4f))
    drawRoundRect(c, Offset(75.5f, y), Size(8f, 13f), CornerRadius(4f))
}

/** The standard soft cube: feet and arms tucked behind a glossy body. */
private fun DrawScope.cube(base: Color, top: Float = 36f) {
    feet(base)
    arms(base)
    block(22f, top, 78f, 84f, 17f, base)
}

private fun DrawScope.eyes(p: CompanionPose, style: Eyes, cy: Float = 58f, gap: Float = 11f, color: Color = Ink) {
    val dx = p.lookX * 2.2f
    val dy = p.lookY * 1.6f
    val chosen = if (p.rest) Eyes.Content else style
    for (side in listOf(-1f, 1f)) {
        val x = 50f + side * gap + dx
        val y = cy + dy
        when {
            chosen == Eyes.Happy -> drawPath(Path().apply { moveTo(x - 4f, y + 2f); quadraticTo(x, y - 4.5f, x + 4f, y + 2f) },
                color, style = Stroke(2.6f, cap = StrokeCap.Round))
            chosen == Eyes.Content -> drawPath(Path().apply { moveTo(x - 4f, y - 1f); quadraticTo(x, y + 4f, x + 4f, y - 1f) },
                color, style = Stroke(2.6f, cap = StrokeCap.Round))
            chosen == Eyes.Wink && side > 0 -> drawPath(Path().apply { moveTo(x + 3f, y - 3.5f); lineTo(x - 2.5f, y); lineTo(x + 3f, y + 3.5f) },
                color, style = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            else -> {
                val h = 10f * (1f - p.blink.coerceIn(0f, 1f) * .88f)
                drawRoundRect(color, Offset(x - 2.8f, y - h / 2f), Size(5.6f, h), CornerRadius(2.8f))
                if (h > 6f) drawCircle(Color.White.copy(alpha = .85f), .95f, Offset(x - 1f, y - h / 2f + 2.2f))
            }
        }
    }
}

private fun DrawScope.cheeks(cy: Float = 66f, gap: Float = 17f) {
    drawOval(Blush.copy(alpha = .38f), Offset(50f - gap - 4f, cy - 2f), Size(8f, 4f))
    drawOval(Blush.copy(alpha = .38f), Offset(50f + gap - 4f, cy - 2f), Size(8f, 4f))
}

/** A four-pointed twinkle; it breathes with [t]. */
private fun DrawScope.sparkle(cx: Float, cy: Float, r: Float, color: Color, t: Float = 0f, offset: Float = 0f) {
    val k = r * (.85f + .15f * wave(t, 2.2f, offset))
    drawPath(Path().apply {
        moveTo(cx, cy - k); quadraticTo(cx, cy, cx + k, cy); quadraticTo(cx, cy, cx, cy + k)
        quadraticTo(cx, cy, cx - k, cy); quadraticTo(cx, cy, cx, cy - k); close()
    }, color)
}

/** Short "noticing" strokes beside a companion's head. */
private fun DrawScope.tick(cx: Float, cy: Float, color: Color) {
    for (i in -1..1) {
        val a = (-60f + i * 30f) * PI.toFloat() / 180f
        drawLine(color, Offset(cx + cos(a) * 3f, cy + sin(a) * 3f), Offset(cx + cos(a) * 7.5f, cy + sin(a) * 7.5f), 1.8f, StrokeCap.Round)
    }
}

private fun DrawScope.zzz(x: Float, y: Float, color: Color, t: Float) {
    for (i in 0..2) {
        val k = 3f + i * 1.6f
        val rise = ((t * .35f + i / 3f) % 1f)
        val px = x + i * 6f
        val py = y - i * 6f - rise * 2f
        drawPath(Path().apply { moveTo(px, py); lineTo(px + k, py); lineTo(px, py + k); lineTo(px + k, py + k) },
            color.copy(alpha = color.alpha * (1f - abs(rise - .5f))), style = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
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

private fun shield(cx: Float, cy: Float, w: Float, h: Float) = Path().apply {
    moveTo(cx, cy - h / 2f)
    quadraticTo(cx + w * .3f, cy - h * .38f, cx + w / 2f, cy - h * .36f)
    lineTo(cx + w / 2f, cy - h * .02f)
    quadraticTo(cx + w * .45f, cy + h * .34f, cx, cy + h / 2f)
    quadraticTo(cx - w * .45f, cy + h * .34f, cx - w / 2f, cy - h * .02f)
    lineTo(cx - w / 2f, cy - h * .36f)
    quadraticTo(cx - w * .3f, cy - h * .38f, cx, cy - h / 2f)
    close()
}

private fun DrawScope.lock(cx: Float, cy: Float, k: Float, color: Color = Color.White) {
    drawArc(color, 180f, 180f, false, Offset(cx - 3f * k, cy - 6.2f * k), Size(6f * k, 7f * k), style = Stroke(1.6f * k))
    drawRoundRect(color, Offset(cx - 4.5f * k, cy - 2.6f * k), Size(9f * k, 7.4f * k), CornerRadius(1.6f * k))
    drawCircle(Night.copy(alpha = .7f), 1f * k, Offset(cx, cy + .9f * k))
}

private fun DrawScope.headphones(band: Color, cup: Color, face: Color, wide: Float, p: CompanionPose, bars: Color) {
    drawArc(band, 180f, 180f, false, Offset(50f - wide, 22f), Size(wide * 2f, wide * 1.9f), style = Stroke(5f, cap = StrokeCap.Round))
    drawArc(band.lift(.3f), 200f, 60f, false, Offset(50f - wide, 22f), Size(wide * 2f, wide * 1.9f), style = Stroke(1.4f, cap = StrokeCap.Round))
    for (side in listOf(-1f, 1f)) {
        val cx = 50f + side * (wide + 1f)
        block(cx - 8f, 43f, cx + 8f, 70f, 7.5f, cup)
        drawRoundRect(face, Offset(cx - 5.2f, 47f), Size(10.4f, 19f), CornerRadius(5f))
    }
    // The waveform follows the voice; still, it rests at a low line.
    val cx = 50f - (wide + 1f)
    for (i in 0..3) {
        val amp = .25f + .75f * p.glow * (.55f + .45f * wave(p.t, 9f, i * 1.7f))
        val h = 2.5f + 9f * amp * (if (i == 1 || i == 2) 1f else .65f)
        drawLine(bars, Offset(cx - 3.3f + i * 2.2f, 56.5f - h / 2f), Offset(cx - 3.3f + i * 2.2f, 56.5f + h / 2f), 1.4f, StrokeCap.Round)
    }
}

private fun DrawScope.screenFace(l: Float, t: Float, r: Float, b: Float) {
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF262A55), Color(0xFF14163A)), t, b), Offset(l, t), Size(r - l, b - t), CornerRadius(9f))
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .14f), Color.Transparent), t, t + (b - t) * .5f),
        Offset(l + 3f, t + 2f), Size(r - l - 6f, (b - t) * .35f), CornerRadius(6f))
}

/** A terminal prompt; the cursor blinks, twice as fast while thinking (look up), and goes dark at rest. */
private fun DrawScope.prompt(cx: Float, cy: Float, k: Float, p: CompanionPose) {
    val color = if (p.rest) Cyan.copy(alpha = .35f) else Cyan
    drawPath(Path().apply { moveTo(cx - 9f * k, cy - 5f * k); lineTo(cx - 3f * k, cy); lineTo(cx - 9f * k, cy + 5f * k) },
        color, style = Stroke(2.6f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val speed = if (p.lookY < -.4f) 6f else 3f
    if (!p.rest && wave(p.t, speed) > -.2f)
        drawLine(color, Offset(cx + 1f * k, cy + 5f * k), Offset(cx + 9f * k, cy + 5f * k), 2.6f * k, StrokeCap.Round)
}

private fun DrawScope.sideKnobs(base: Color, y: Float = 50f) {
    drawRoundRect(base.sink(.15f), Offset(13f, y), Size(7f, 14f), CornerRadius(3f))
    drawRoundRect(base.sink(.15f), Offset(80f, y), Size(7f, 14f), CornerRadius(3f))
}

private fun DrawScope.wing(side: Float, flap: Float, tint: Color = Color.White) {
    val x0 = 50f + side * 22f
    val path = Path().apply {
        moveTo(x0, 52f)
        cubicTo(x0 + side * 9f, 36f, x0 + side * 22f, 36f, x0 + side * 25f, 42f)
        cubicTo(x0 + side * 22f, 46f, x0 + side * 23f, 50f, x0 + side * 19f, 52f)
        cubicTo(x0 + side * 18f, 56f, x0 + side * 15f, 60f, x0 + side * 9f, 60f)
        cubicTo(x0 + side * 5f, 62f, x0, 61f, x0, 58f)
        close()
    }
    rotate(side * flap, Offset(x0, 55f)) {
        drawPath(path, Brush.verticalGradient(listOf(tint, tint.sink(.08f).copy(alpha = .95f)), 36f, 62f))
        drawPath(path, Color(0xFFCCC8E6), style = Stroke(.8f))
        drawLine(Color(0xFFD9D5EE), Offset(x0 + side * 6f, 52f), Offset(x0 + side * 17f, 46f), .8f, StrokeCap.Round)
    }
}

private fun cloud(vararg circles: Triple<Float, Float, Float>) = circles.fold(Path()) { acc, (x, y, r) ->
    Path().apply { op(acc, Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(x, y), r)) }, PathOperation.Union) }
}

private fun DrawScope.ring(back: Boolean, cx: Float, cy: Float, rx: Float, ry: Float, tilt: Float, color: Color, width: Float = 2.6f) {
    rotate(tilt, Offset(cx, cy)) {
        drawArc(color, if (back) 180f else 0f, 180f, false, Offset(cx - rx, cy - ry), Size(rx * 2f, ry * 2f), style = Stroke(width, cap = StrokeCap.Round))
    }
}

private fun DrawScope.leaf(cx: Float, cy: Float, w: Float, h: Float, angle: Float, color: Color) {
    rotate(angle, Offset(cx, cy)) {
        drawOval(Brush.verticalGradient(listOf(color.lift(.25f), color.sink(.1f)), cy - h / 2f, cy + h / 2f), Offset(cx - w / 2f, cy - h / 2f), Size(w, h))
        drawLine(color.sink(.25f).copy(alpha = .5f), Offset(cx, cy - h * .38f), Offset(cx, cy + h * .38f), .7f)
    }
}

private fun DrawScope.daisy(cx: Float, cy: Float, k: Float) {
    for (i in 0 until 8) rotate(i * 45f, Offset(cx, cy)) {
        drawOval(Color.White, Offset(cx - 2.6f * k, cy - 9.5f * k), Size(5.2f * k, 8f * k))
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE07A), Color(0xFFF2B630)), Offset(cx - k, cy - k), 4.5f * k), 3.6f * k, Offset(cx, cy))
}

private fun DrawScope.beret(cx: Float, cy: Float, color: Color, tilt: Float) = rotate(tilt, Offset(cx, cy)) {
    drawCircle(color.sink(.1f), 2.6f, Offset(cx - 2f, cy - 9f))
    drawOval(Brush.verticalGradient(listOf(color.lift(.25f), color.sink(.15f)), cy - 8f, cy + 8f), Offset(cx - 27f, cy - 8f), Size(54f, 16f))
    drawOval(Color.White.copy(alpha = .25f), Offset(cx - 16f, cy - 6f), Size(18f, 5f))
}

private fun DrawScope.palette(cx: Float, cy: Float, flip: Float) {
    val path = Path().apply {
        moveTo(cx - 14f * flip, cy)
        cubicTo(cx - 14f * flip, cy - 10f, cx + 12f * flip, cy - 12f, cx + 14f * flip, cy - 2f)
        cubicTo(cx + 15f * flip, cy + 6f, cx + 6f * flip, cy + 4f, cx + 4f * flip, cy + 8f)
        cubicTo(cx + 2f * flip, cy + 12f, cx - 14f * flip, cy + 10f, cx - 14f * flip, cy)
        close()
    }
    gloss(path, Color(0xFFF6EBDD), cy - 10f, cy + 10f)
    listOf(Color(0xFFFF6B6B) to (-8f to -3f), Color(0xFFFFC94D) to (-2f to -6f), Color(0xFF5DD39E) to (5f to -5f),
        Color(0xFF5B8CFF) to (-7f to 4f)).forEach { (color, at) ->
        drawCircle(color, 2.4f, Offset(cx + at.first * flip, cy + at.second))
    }
}

private fun DrawScope.brush(x: Float, y: Float, angle: Float, tip: Color) = rotate(angle, Offset(x, y)) {
    drawRoundRect(Color(0xFF9A6B45), Offset(x - 1.4f, y - 12f), Size(2.8f, 20f), CornerRadius(1.4f))
    drawRoundRect(Color(0xFFC9CDD8), Offset(x - 1.8f, y - 15f), Size(3.6f, 4f), CornerRadius(.8f))
    drawPath(Path().apply { moveTo(x - 2f, y - 15f); quadraticTo(x, y - 23f, x + 2f, y - 15f); close() }, tip)
}

// ---------------------------------------------------------------- the companions

private fun DrawScope.character(c: VoiceCompanion, p: CompanionPose) {
    val body = c.body
    val accent = c.accent
    val t = p.t
    when (c) {
        VoiceCompanion.Halo -> {
            val flap = 4f * wave(t, 2.4f)
            wing(-1f, flap); wing(1f, flap)
            cube(body)
            eyes(p, Eyes.Happy)
            val hy = 20f + 1.2f * wave(t, 1.6f)
            drawOval(Brush.radialGradient(listOf(accent.copy(alpha = .25f + .2f * p.glow), Color.Transparent), Offset(50f, hy + 4f), 24f),
                Offset(26f, hy - 6f), Size(48f, 20f))
            drawOval(Brush.horizontalGradient(listOf(accent.lift(.4f), accent, accent.sink(.1f), accent.lift(.3f)), 32f, 68f),
                Offset(33f, hy), Size(34f, 9f), style = Stroke(3.2f))
            sparkle(84f, 24f, 4.5f, accent.lift(.3f), t)
        }
        VoiceCompanion.Pebble -> {
            feet(body)
            val rock = Path().apply {
                moveTo(23f, 54f); cubicTo(21f, 41f, 33f, 32f, 47f, 33f); cubicTo(64f, 31f, 78f, 38f, 79f, 53f)
                cubicTo(81f, 68f, 78f, 84f, 61f, 84f); lineTo(38f, 84f); cubicTo(24f, 84f, 24f, 67f, 23f, 54f); close()
            }
            gloss(rock, body, 32f, 84f)
            drawCircle(body.sink(.12f).copy(alpha = .5f), 1.6f, Offset(66f, 72f))
            drawCircle(body.sink(.12f).copy(alpha = .5f), 1.1f, Offset(31f, 68f))
            drawOval(Brush.verticalGradient(listOf(accent.lift(.2f), accent.sink(.15f)), 30f, 40f), Offset(29f, 31f), Size(22f, 9f))
            leaf(54f, 30f, 6f, 11f, 35f, accent)
            eyes(p, Eyes.Dots, cy = 57f)
            drawLine(Color(0xFF8A5A3B), Offset(36f, 37f), Offset(72f, 72f), 3f, StrokeCap.Round)
            block(62f, 64f, 82f, 81f, 4f, Color(0xFFB9825A))
            drawRoundRect(Color(0xFF9E6B47), Offset(62f, 64f), Size(20f, 7f), CornerRadius(3.5f))
            drawCircle(Color(0xFFE8C07A), 1.2f, Offset(72f, 70f))
            tick(80f, 30f, Color(0xFFB8BED0))
        }
        VoiceCompanion.Bloom -> {
            cube(body)
            leaf(36f, 36f, 8f, 16f, -55f, Color(0xFF4FAE52)); leaf(64f, 36f, 8f, 16f, 55f, Color(0xFF4FAE52))
            leaf(44f, 32f, 7f, 13f, -20f, Color(0xFF63C060)); leaf(57f, 31f, 7f, 13f, 25f, Color(0xFF63C060))
            daisy(50f, 30f, 1f)
            daisy(77f, 46f, .55f)
            cheeks()
            eyes(p, Eyes.Happy)
        }
        VoiceCompanion.Echo -> {
            cube(body)
            eyes(p, Eyes.Content)
            headphones(accent.sink(.25f), accent, Color(0xFF2B2F7A), 33f, p, Color(0xFF9FDBFF))
            // Sound arcs that open wider with the voice.
            for (i in 0..1) {
                val r = 6f + i * 5f + 2f * p.glow
                drawArc(accent.lift(.35f).copy(alpha = .75f - i * .3f), -60f, 60f, false, Offset(84f - r, 30f - r), Size(r * 2f, r * 2f),
                    style = Stroke(1.8f, cap = StrokeCap.Round))
            }
        }
        VoiceCompanion.Scout -> {
            block(75f, 47f, 88f, 75f, 5f, Color(0xFF8D8C9E))
            drawLine(Color(0xFF6E6D80), Offset(76f, 56f), Offset(87f, 56f), 1f)
            cube(body)
            eyes(p, Eyes.Wink, cy = 59f)
            drawOval(Brush.verticalGradient(listOf(accent.lift(.2f), accent.sink(.1f)), 32f, 42f), Offset(16f, 32f), Size(68f, 10f))
            block(29f, 14f, 71f, 38f, 12f, accent)
            drawRect(Color(0xFF7B5536), Offset(29.5f, 29f), Size(41f, 4.5f))
            drawCircle(Color(0xFFDDE8F5), 4.6f, Offset(62f, 24f))
            drawCircle(Color(0xFF7B5536), 4.6f, Offset(62f, 24f), style = Stroke(1.2f))
            drawLine(Color(0xFFE5484D), Offset(62f, 24f), Offset(64f, 21f), 1.2f, StrokeCap.Round)
            rotate(-12f, Offset(26f, 74f)) {
                block(16f, 66f, 34f, 82f, 2f, Color(0xFFF4ECD8))
                drawLine(Color(0xFFD7CBB0), Offset(22f, 66f), Offset(22f, 82f), .8f)
                drawLine(Color(0xFFD7CBB0), Offset(28f, 66f), Offset(28f, 82f), .8f)
                drawCircle(Color(0xFFE5484D), 1.8f, Offset(25f, 73f))
            }
            tick(84f, 28f, accent.lift(.2f))
        }
        VoiceCompanion.Glint -> {
            feet(body.sink(.05f))
            val gem = Path().apply { moveTo(50f, 31f); lineTo(77f, 43f); lineTo(78f, 70f); lineTo(50f, 85f); lineTo(22f, 70f); lineTo(23f, 43f); close() }
            drawPath(gem, Brush.linearGradient(listOf(body.lift(.35f), body, accent), Offset(22f, 31f), Offset(78f, 85f)))
            val facet = Color.White.copy(alpha = .35f)
            listOf(Offset(77f, 43f), Offset(78f, 70f), Offset(22f, 70f), Offset(23f, 43f)).forEach {
                drawLine(facet, Offset(50f, 50f), it, .8f)
            }
            drawLine(facet, Offset(50f, 31f), Offset(50f, 50f), .8f)
            drawPath(gem, Color.White.copy(alpha = .4f), style = Stroke(.9f, join = StrokeJoin.Round))
            for ((x, h, a) in listOf(Triple(30f, 18f, -18f), Triple(38f, 12f, 8f))) rotate(a, Offset(x, 34f)) {
                val shard = Path().apply { moveTo(x, 34f - h); lineTo(x + 3.5f, 34f - h * .35f); lineTo(x, 34f); lineTo(x - 3.5f, 34f - h * .35f); close() }
                drawPath(shard, Brush.verticalGradient(listOf(Color.White, accent.lift(.2f)), 34f - h, 34f))
            }
            eyes(p, Eyes.Dots, cy = 59f)
            sparkle(80f, 30f, 4f, Color.White, t)
        }
        VoiceCompanion.Mellow -> {
            cube(body)
            eyes(p, Eyes.Content, cy = 59f, color = Color(0xFF1E1A4A))
            val cap = Path().apply {
                moveTo(21f, 45f); cubicTo(21f, 26f, 40f, 18f, 56f, 20f); quadraticTo(76f, 22f, 85f, 37f)
                quadraticTo(73f, 30f, 66f, 32f); cubicTo(75f, 36f, 79f, 40f, 79f, 45f); close()
            }
            gloss(cap, accent, 18f, 45f)
            val moon = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(40f, 31f), 4.5f)) }
            moon.op(moon, Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(42.5f, 29.5f), 4f)) }, PathOperation.Difference)
            drawPath(moon, Color(0xFFF4D67E))
            block(19f, 40f, 81f, 48f, 4f, Color(0xFFCFC9F5))
            ball(86f, 39f, 4.5f, Color(0xFFE6E2FF))
            val pillow = cloud(Triple(34f, 76f, 9f), Triple(50f, 73f, 11f), Triple(66f, 76f, 9f), Triple(50f, 80f, 9f))
            gloss(pillow, Color(0xFFDCD8FA), 62f, 89f)
            zzz(74f, 18f, Color(0xFFCFC9F5), t)
        }
        VoiceCompanion.Coco -> {
            cube(body)
            eyes(p, Eyes.Happy, cy = 58f)
            val hat = Path().apply {
                addRoundRect(RoundRect(22f, 20f, 78f, 46f, topLeftCornerRadius = CornerRadius(28f, 24f),
                    topRightCornerRadius = CornerRadius(28f, 24f), bottomRightCornerRadius = CornerRadius(3f), bottomLeftCornerRadius = CornerRadius(3f)))
            }
            gloss(hat, Color(0xFFE6A777), 20f, 46f)
            for (x in listOf(32f, 41f, 50f, 59f, 68f)) drawLine(Color(0xFFC98656).copy(alpha = .5f), Offset(x, 25f), Offset(x, 41f), 1f)
            block(20f, 40f, 80f, 48f, 4f, Color(0xFFD49465))
            ball(50f, 18f, 5.5f, Color(0xFFF2D6BD))
            block(21f, 66f, 79f, 73f, 3.5f, accent)
            block(56f, 68f, 64f, 85f, 3f, accent.sink(.06f))
            block(62f, 70f, 77f, 85f, 3f, Color(0xFFFFF8EE))
            drawArc(Color(0xFFEDE3D3), -90f, 180f, false, Offset(73f, 73f), Size(8f, 8f), style = Stroke(2f))
            drawPath(Path().apply { moveTo(69.5f, 79.5f); cubicTo(66f, 76f, 68f, 73.5f, 69.5f, 75.5f); cubicTo(71f, 73.5f, 73f, 76f, 69.5f, 79.5f) }, Color(0xFFE5677A))
            for (i in 0..1) {
                val x = 67f + i * 5f
                val rise = (t * .5f + i * .5f) % 1f
                drawPath(Path().apply { moveTo(x, 67f - rise * 3f); cubicTo(x - 2.5f, 63f - rise * 3f, x + 2.5f, 60f - rise * 3f, x, 56f - rise * 3f) },
                    Color(0xFFB9AFA4).copy(alpha = .7f * (1f - rise)), style = Stroke(1.4f, cap = StrokeCap.Round))
            }
        }
        VoiceCompanion.Piko -> {
            drawLine(body.sink(.2f), Offset(50f, 36f), Offset(50f, 23f), 2f, StrokeCap.Round)
            ball(50f, 20f, 3.6f, accent)
            feet(body)
            sideKnobs(body)
            block(20f, 35f, 80f, 82f, 16f, body)
            screenFace(27f, 43f, 73f, 72f)
            prompt(50f, 57f, 1f, p)
            rotate(30f, Offset(82f, 70f)) {
                drawRoundRect(Color(0xFFA9B0C8), Offset(80.5f, 64f), Size(3.5f, 18f), CornerRadius(1.7f))
                drawCircle(Color(0xFFC3C9DD), 4.5f, Offset(82.2f, 62f))
                drawRect(body, Offset(80.7f, 56f), Size(3f, 5f))
            }
            tick(80f, 24f, accent)
        }
        VoiceCompanion.Haven -> {
            val cape = Path().apply { moveTo(26f, 44f); lineTo(74f, 44f); quadraticTo(84f, 66f, 86f, 88f); quadraticTo(50f, 92f, 14f, 88f); quadraticTo(16f, 66f, 26f, 44f); close() }
            gloss(cape, accent.sink(.1f), 44f, 90f)
            cube(body)
            drawPath(Path().apply { moveTo(34f, 46f); lineTo(50f, 54f); lineTo(66f, 46f) }, accent.lift(.15f), style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val badge = shield(50f, 72f, 16f, 18f)
            gloss(badge, accent, 63f, 81f)
            lock(50f, 73f, .9f)
            eyes(p, Eyes.Dots, cy = 57f)
            sparkle(83f, 30f, 4.5f, Color(0xFFE9E6FF), t)
        }
        VoiceCompanion.Vault -> {
            cube(body)
            eyes(p, Eyes.Dots, cy = 57f)
            block(20f, 63f, 80f, 70f, 3.5f, accent)
            rotate(18f * wave(t, 1.8f) * .3f, Offset(70f, 67f)) { block(66f, 66f, 74f, 86f, 3f, accent.sink(.08f)) }
            val big = shield(33f, 70f, 26f, 30f)
            drawPath(big, Color(0xFFE6E8F5))
            withTransform({ scale(.86f, .86f, Offset(33f, 70f)) }) {
                gloss(big, accent, 55f, 85f)
            }
            lock(33f, 71f, 1.15f)
            tick(80f, 26f, Gold)
        }
        VoiceCompanion.Syntax -> {
            feet(body)
            sideKnobs(body, 48f)
            block(17f, 32f, 83f, 82f, 17f, body)
            screenFace(25f, 41f, 75f, 72f)
            prompt(50f, 56f, 1.25f, p)
        }
        VoiceCompanion.Orbit -> {
            val theta = t * .9f
            val mx = 50f + 40f * cos(theta)
            val my = 60f + 11f * sin(theta)
            drawOval(Brush.radialGradient(listOf(accent.copy(alpha = .45f), Color.Transparent), Offset(50f, 91f), 14f), Offset(36f, 88f), Size(28f, 6f))
            ring(true, 50f, 58f, 41f, 11f, -12f, accent.lift(.15f))
            if (sin(theta) < 0) ball(mx, my, 4f, Color(0xFFE6EAFF))
            ball(50f, 55f, 27f, body)
            eyes(p, Eyes.Dots, cy = 54f, gap = 10f)
            ring(false, 50f, 58f, 41f, 11f, -12f, accent.lift(.15f))
            if (sin(theta) >= 0) ball(mx, my, 4f, Color(0xFFE6EAFF))
            sparkle(80f, 22f, 5f, Color.White, t)
        }
        VoiceCompanion.Pulse -> {
            feet(body)
            sideKnobs(body, 48f)
            block(18f, 34f, 82f, 82f, 20f, body)
            screenFace(24f, 43f, 76f, 70f)
            val color = if (p.rest) accent.copy(alpha = .4f) else accent
            val amp = if (p.rest) 0f else 5f + 7f * p.glow
            val spike = 30f + ((t * 14f) % 40f)
            drawPath(Path().apply {
                moveTo(28f, 57f); lineTo(spike - 5f, 57f); lineTo(spike - 2.5f, 57f - amp * .4f); lineTo(spike, 57f + amp * .6f)
                lineTo(spike + 2.5f, 57f - amp); lineTo(spike + 5f, 57f); lineTo(72f, 57f)
            }, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            for (i in 0..2) drawRoundRect(accent, Offset(78f + i * 4f, 22f - i * 4f), Size(2.6f, 6f + i * 4f), CornerRadius(1.3f))
        }
        VoiceCompanion.Quill -> {
            cube(body)
            eyes(p, Eyes.Dots, cy = 56f)
            rotate(-8f, Offset(29f, 73f)) {
                block(16f, 61f, 42f, 86f, 3f, Color(0xFFFBF5E6))
                for (y in listOf(70f, 75f, 80f)) drawLine(Color(0xFFB9C1E0), Offset(20f, y), Offset(38f, y), 1.2f, StrokeCap.Round)
                for (x in listOf(21f, 27f, 33f, 39f)) drawCircle(Color(0xFF7D86A8), 1.3f, Offset(x - 1f, 62f))
            }
            rotate(28f, Offset(74f, 62f)) {
                block(71.5f, 42f, 77.5f, 76f, 3f, accent)
                drawRoundRect(Color(0xFFDDE0EE), Offset(71.5f, 68f), Size(6f, 3f))
                drawPath(Path().apply { moveTo(71.5f, 76f); lineTo(74.5f, 84f); lineTo(77.5f, 76f); close() }, Color(0xFF2B2B44))
            }
            tick(80f, 26f, Gold)
        }
        VoiceCompanion.Frame -> {
            feet(body)
            sideKnobs(body, 48f)
            block(16f, 33f, 84f, 81f, 16f, body)
            val l = 23f; val top = 40f; val r = 77f; val b = 74f
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2F3A86), Color(0xFF6672D8)), top, b), Offset(l, top), Size(r - l, b - top), CornerRadius(8f))
            clipPath(Path().apply { addRoundRect(RoundRect(l, top, r, b, CornerRadius(8f))) }) {
                drawCircle(accent.copy(alpha = if (p.rest) .5f else 1f), 4.5f + .8f * p.glow, Offset(64f, 51f))
                drawPath(Path().apply { moveTo(l, b); lineTo(40f, 56f); lineTo(52f, 66f); lineTo(60f, 59f); lineTo(r, b); close() },
                    Brush.verticalGradient(listOf(Color(0xFFB49BFF), Color(0xFF7F6FE0)), 56f, b))
                drawPath(Path().apply { moveTo(l, b); lineTo(34f, 64f); lineTo(46f, b); close() }, Color(0xFFF08FC0).copy(alpha = .8f))
            }
            val k = 5f
            val bracket = Color.White.copy(alpha = .85f)
            for ((x, y, sx, sy) in listOf(floatArrayOf(27f, 44f, 1f, 1f), floatArrayOf(73f, 44f, -1f, 1f), floatArrayOf(27f, 70f, 1f, -1f), floatArrayOf(73f, 70f, -1f, -1f)).map { listOf(it[0], it[1], it[2], it[3]) }) {
                drawPath(Path().apply { moveTo(x, y + sy * k); lineTo(x, y); lineTo(x + sx * k, y) }, bracket, style = Stroke(1.5f, cap = StrokeCap.Round))
            }
        }
        VoiceCompanion.Nova -> {
            cube(body)
            eyes(p, Eyes.Happy, cy = 59f)
            headphones(Color(0xFF2E3170), Color(0xFF3B3F8F), Brush.radialGradient(listOf(accent.lift(.3f), accent), Offset(16f, 56f), 10f).let { accent }, 35f, p, Color(0xFFE3F2FF))
            sparkle(82f, 22f, 5f, Gold, t)
            sparkle(90f, 32f, 3f, Gold, t, 1.4f)
        }
        VoiceCompanion.Shell -> {
            feet(body)
            block(20f, 50f, 80f, 85f, 15f, body)
            val dome = Path().apply { addArc(androidx.compose.ui.geometry.Rect(16f, 18f, 84f, 86f), 180f, 180f); close() }
            drawPath(dome, Brush.verticalGradient(listOf(Color(0xFFBFD0FF), body.lift(.1f), body.sink(.1f)), 18f, 52f))
            clipPath(dome) {
                val hex = Color.White.copy(alpha = .3f)
                for (row in 0..3) for (col in -1..5) {
                    val cx = 16f + col * 12f + (if (row % 2 == 1) 6f else 0f)
                    val cy = 22f + row * 10f
                    drawPath(Path().apply { for (i in 0 until 6) { val a = (i * 60f + 30f) * PI.toFloat() / 180f; val x = cx + cos(a) * 6.2f; val y = cy + sin(a) * 6.2f; if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() },
                        hex, style = Stroke(.8f))
                }
                drawOval(Color.White.copy(alpha = .35f), Offset(26f, 22f), Size(26f, 9f))
            }
            drawPath(dome, Color.White.copy(alpha = .35f), style = Stroke(.9f))
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF23275A), Color(0xFF15173A)), 45f, 70f), Offset(31f, 45f), Size(38f, 25f), CornerRadius(11f))
            eyes(p, Eyes.Dots, cy = 57f, gap = 8f, color = accent)
            val badge = shield(72f, 76f, 11f, 13f)
            gloss(badge, Color(0xFF3448B8), 70f, 83f)
            drawPath(Path().apply { moveTo(69.5f, 76f); lineTo(71.5f, 78f); lineTo(75f, 74f) }, Color.White, style = Stroke(1.1f, cap = StrokeCap.Round))
        }
        VoiceCompanion.Still -> {
            block(14f, 52f, 86f, 88f, 24f, body)
            eyes(p, Eyes.Content, cy = 67f, gap = 12f)
            val blanket = Path().apply { moveTo(46f, 53f); cubicTo(62f, 50f, 84f, 52f, 90f, 64f); quadraticTo(92f, 80f, 86f, 89f); lineTo(46f, 89f); cubicTo(54f, 78f, 40f, 64f, 46f, 53f); close() }
            gloss(blanket, accent, 50f, 89f)
            for ((x, y) in listOf(60f to 62f, 74f to 70f, 66f to 80f, 82f to 61f)) sparkle(x, y, 1.8f, Color(0xFFE8E4FF), t, x)
            val moon = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(78f, 79f), 4.5f)) }
            moon.op(moon, Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(80.5f, 77.5f), 4f)) }, PathOperation.Difference)
            drawPath(moon, Color(0xFFF4D67E))
            zzz(66f, 34f, accent.lift(.35f), t)
        }
        VoiceCompanion.Mode -> {
            cube(body)
            eyes(p, Eyes.Dots, cy = 58f)
            beret(48f, 34f, accent, -8f)
            brush(84f, 64f, 14f, Color(0xFFE85D9A))
            palette(72f, 76f, 1f)
            sparkle(84f, 26f, 4f, Color.White, t)
        }
        VoiceCompanion.Drift -> {
            ball(13f, 74f, 6f, body)
            val puff = cloud(Triple(32f, 64f, 15f), Triple(50f, 52f, 20f), Triple(69f, 62f, 16f), Triple(50f, 70f, 17f), Triple(36f, 74f, 11f), Triple(64f, 74f, 11f))
            gloss(puff, body, 32f, 86f)
            eyes(p, Eyes.Dots, cy = 61f)
            ball(88f, 70f, 5f, body)
            sparkle(80f, 30f, 4f, Color.White, t)
            sparkle(88f, 40f, 2.4f, Color.White, t, 2f)
        }
        VoiceCompanion.Neko -> {
            drawPath(Path().apply { moveTo(72f, 80f); cubicTo(92f, 78f, 94f, 58f, 84f, 50f) }, body.sink(.08f), style = Stroke(6f, cap = StrokeCap.Round))
            for (side in listOf(-1f, 1f)) {
                val ear = Path().apply { moveTo(50f + side * 26f, 46f); lineTo(50f + side * 24f, 25f); lineTo(50f + side * 10f, 38f); close() }
                drawPath(ear, body.lift(.15f))
                drawPath(ear, body.lift(.15f), style = Stroke(5f, join = StrokeJoin.Round))
                drawPath(Path().apply { moveTo(50f + side * 22f, 40f); lineTo(50f + side * 22.5f, 30f); lineTo(50f + side * 15f, 37f); close() }, Blush.copy(alpha = .55f))
            }
            cube(body)
            eyes(p, Eyes.Happy, cy = 57f)
            drawCircle(Blush, 1.4f, Offset(50f, 63f))
            for (side in listOf(-1f, 1f)) for (i in -1..1) {
                drawLine(Color.White.copy(alpha = .75f), Offset(50f + side * 21f, 63f + i * 2.6f), Offset(50f + side * 29f, 62f + i * 4f), .8f, StrokeCap.Round)
            }
            block(22f, 68f, 78f, 74f, 3f, accent)
            ball(50f, 77.5f, 4.6f, Gold)
            drawLine(Color(0xFF9A7420), Offset(48f, 79f), Offset(52f, 79f), .9f, StrokeCap.Round)
            tick(82f, 26f, body.sink(.1f))
        }
        VoiceCompanion.Terra -> {
            cube(body)
            val greens = listOf(Color(0xFF3E9C48), Color(0xFF58B85A), Color(0xFF7ED36F))
            for (i in 0..8) {
                val a = -80f + i * 20f
                val rad = a * PI.toFloat() / 180f
                leaf(50f + sin(rad) * 21f, 38f - cos(rad) * 6f, 9f, 18f, a, greens[i % 3])
            }
            for (i in 0..4) leaf(36f + i * 7f, 32f + (if (i % 2 == 0) 0f else -3f), 8f, 14f, -30f + i * 15f, greens[(i + 1) % 3])
            daisy(36f, 31f, .4f); daisy(62f, 28f, .45f)
            for (side in listOf(-1f, 1f)) {
                val cx = 50f + side * 17f
                for ((dx, dy) in listOf(0f to -1.6f, 1.6f to 0f, 0f to 1.6f, -1.6f to 0f)) drawCircle(Color(0xFFB5F0A0), 1.3f, Offset(cx + dx, 67f + dy))
            }
            eyes(p, Eyes.Dots, cy = 58f)
            for (i in 0..2) drawCircle(Gold.copy(alpha = .5f + .5f * wave(t, 2f, i * 2f)), 1.3f, Offset(18f + i * 32f, 28f + (i % 2) * 40f))
        }
        VoiceCompanion.Luna -> {
            val moon = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(64f, 32f), 22f)) }
            moon.op(moon, Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(56f, 26f), 18f)) }, PathOperation.Difference)
            drawPath(moon, Brush.radialGradient(listOf(accent.lift(.4f), accent), Offset(76f, 34f), 22f))
            cube(body)
            for ((x, y) in listOf(30f to 46f, 40f to 72f, 68f to 48f, 30f to 64f, 72f to 66f, 58f to 42f)) drawCircle(Color.White.copy(alpha = .7f), .8f, Offset(x, y))
            eyes(p, Eyes.Content, cy = 58f, color = Color(0xFFE9E6FF))
            drawPath(star(56f, 74f, 4.2f, 1.9f), accent)
            val fog = cloud(Triple(26f, 86f, 7f), Triple(36f, 85f, 8f), Triple(64f, 86f, 8f), Triple(74f, 86f, 6f))
            gloss(fog, Color(0xFFCBC6F2), 78f, 93f)
            sparkle(26f, 22f, 3.5f, Color.White, t)
            sparkle(88f, 60f, 2.6f, Color.White, t, 2f)
        }
        VoiceCompanion.Muse -> {
            palette(24f, 74f, -1f)
            cube(body)
            cheeks()
            eyes(p, Eyes.Dots, cy = 58f)
            beret(52f, 34f, accent, 9f)
            drawPath(star(64f, 30f, 3f, 1.3f), Gold)
            brush(82f, 52f, 22f + 6f * wave(t, 2.6f), Color(0xFFA77BF0))
            tick(86f, 24f, accent.lift(.2f))
        }
        VoiceCompanion.Sprig -> {
            cube(body)
            val sway = 6f * wave(t, 1.7f)
            rotate(sway, Offset(50f, 36f)) {
                drawLine(accent.sink(.1f), Offset(50f, 36f), Offset(50f, 24f), 2.2f, StrokeCap.Round)
                leaf(43f, 22f, 8f, 14f, -55f, accent)
                leaf(57f, 20f, 8f, 14f, 55f, accent.lift(.1f))
                drawPath(Path().apply { moveTo(63f, 13f); quadraticTo(66f, 18f, 63f, 19.5f); quadraticTo(60f, 18f, 63f, 13f); close() }, Color(0xFF9EDCFF))
            }
            cheeks()
            eyes(p, Eyes.Happy, cy = 58f)
            tick(18f, 40f, accent.lift(.2f))
        }
        VoiceCompanion.Puff -> {
            ring(true, 50f, 62f, 38f, 9f, -10f, Color.White.copy(alpha = .85f), 2.2f)
            val flap = 6f * wave(t, 3f)
            wing(-1f, flap, Color(0xFFF7F2FF)); wing(1f, flap, Color(0xFFF7F2FF))
            val puff = cloud(Triple(34f, 62f, 14f), Triple(50f, 52f, 19f), Triple(66f, 62f, 14f), Triple(50f, 70f, 15f))
            gloss(puff, body, 33f, 85f)
            eyes(p, Eyes.Dots, cy = 61f, gap = 10f)
            ring(false, 50f, 62f, 38f, 9f, -10f, Color.White.copy(alpha = .85f), 2.2f)
            val s = star(80f, 26f, 6f, 2.8f)
            drawPath(s, accent); drawPath(s, accent, style = Stroke(1.6f, join = StrokeJoin.Round))
            sparkle(18f, 36f, 3f, Color.White, t)
        }
        VoiceCompanion.Spark -> {
            ring(true, 50f, 60f, 40f, 10f, -14f, accent.lift(.3f), 2f)
            val shape = star(50f, 58f, 34f, 17f)
            val fill = Brush.verticalGradient(listOf(body.lift(.4f), body, accent), 24f, 90f)
            drawPath(shape, fill)
            drawPath(shape, fill, style = Stroke(7f, join = StrokeJoin.Round))
            clipPath(shape) { drawOval(Color.White.copy(alpha = .4f), Offset(36f, 32f), Size(26f, 14f)) }
            eyes(p, Eyes.Wink, cy = 60f, gap = 8f)
            ring(false, 50f, 60f, 40f, 10f, -14f, accent.lift(.3f), 2f)
            sparkle(84f, 22f, 4.5f, body.lift(.3f), t)
            sparkle(16f, 30f, 3f, body.lift(.3f), t, 1.2f)
            tick(28f, 18f, accent)
        }
        VoiceCompanion.Jelly -> {
            for (i in 0..4) {
                val x = 30f + i * 10f
                val path = Path().apply {
                    moveTo(x, 62f)
                    for (k in 1..4) {
                        val y = 62f + k * 7f
                        quadraticTo(x + 3.5f * wave(t, 2.6f, i + k * 1.3f) + (if (k % 2 == 0) 3f else -3f), y - 3.5f, x + 1.5f * wave(t, 2.6f, i + k.toFloat()), y)
                    }
                }
                drawPath(path, body.lift(.25f).copy(alpha = .75f), style = Stroke(3f, cap = StrokeCap.Round))
            }
            val dome = Path().apply {
                moveTo(19f, 64f); cubicTo(17f, 28f, 83f, 28f, 81f, 64f)
                for (i in 0..5) { val x0 = 81f - i * 10.33f; quadraticTo(x0 - 5.2f, 69f, x0 - 10.33f, 64f) }
                close()
            }
            gloss(dome, body, 32f, 68f, .94f)
            drawOval(Brush.radialGradient(listOf(accent.copy(alpha = .35f + .3f * p.glow), Color.Transparent), Offset(50f, 52f), 20f), Offset(30f, 40f), Size(40f, 24f))
            eyes(p, Eyes.Dots, cy = 53f, gap = 10f)
            for (i in 0..2) {
                val rise = (t * .25f + i / 3f) % 1f
                drawCircle(accent.lift(.3f).copy(alpha = .8f * (1f - rise)), 1.6f + i * .9f, Offset(82f + i * 4f, 40f - rise * 18f - i * 4f), style = Stroke(.9f))
            }
        }
        VoiceCompanion.Luma -> {
            val shine = .6f + .4f * p.glow
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .22f * shine), Color.Transparent), Offset(50f, 58f), 42f), 42f, Offset(50f, 58f))
            drawCircle(Gold.sink(.1f), 4.5f, Offset(50f, 13f), style = Stroke(2f))
            block(25f, 33f, 75f, 82f, 8f, body)
            val glass = Brush.radialGradient(listOf(Color(0xFFFFF4D2), accent.lift(.1f * shine), accent.sink(.15f)), Offset(50f, 56f), 28f)
            drawRoundRect(glass, Offset(30f, 38f), Size(40f, 40f), CornerRadius(6f), alpha = .75f + .25f * shine)
            drawLine(body, Offset(40f, 38f), Offset(40f, 44f), 1.6f); drawLine(body, Offset(60f, 38f), Offset(60f, 44f), 1.6f)
            val roof = Path().apply { moveTo(18f, 36f); quadraticTo(34f, 32f, 50f, 18f); quadraticTo(66f, 32f, 82f, 36f); lineTo(76f, 39f); lineTo(24f, 39f); close() }
            gloss(roof, body.lift(.08f), 18f, 39f)
            drawPath(star(50f, 23.5f, 2.6f, 1.2f), Gold)
            block(23f, 79f, 77f, 87f, 4f, body)
            eyes(p, Eyes.Dots, cy = 58f, color = Color(0xFF5A3B1E))
            val flap = 1f - .6f * abs(wave(t, 6f))
            for (side in listOf(-1f, 1f)) drawOval(Gold.lift(.2f), Offset(86f + side * (1f + 3.4f * flap) - 2f * flap, 30f), Size(4f * flap, 5f))
        }
    }
}
