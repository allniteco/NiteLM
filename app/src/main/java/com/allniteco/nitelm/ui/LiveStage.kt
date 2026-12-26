package com.allniteco.nitelm.ui

import android.app.ActivityManager
import android.graphics.RuntimeShader
import android.os.Build
import android.view.RoundedCorner
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.random.Random

/** What Live is doing, as the stage shows it. [energy] is how high the smoke stands without a voice. */
internal enum class LiveMood(val energy: Float) { Waiting(.15f), Listening(.25f), Hearing(.3f), Thinking(.4f), Speaking(.35f), Held(0f) }

/**
 * The smoke's motion, stepped once per frame: a clock and the smoothed level and pitch of the voice.
 * Only [frame] is snapshot state, so a step redraws the stage without recomposing anything.
 */
internal class LiveMotion(random: Random = Random.Default) {
    var frame by mutableIntStateOf(0); private set
    /** The smoke's own clock, in seconds: it runs faster with the voice, and faster still with a high one. */
    var flow = 0f; private set
    /** How high the smoke stands, 0..1. */
    var swell = .25f; private set
    /** The voice's pitch on a log scale, 0 at 80 Hz and 1 at 400 Hz, held through unvoiced moments. */
    var pitch = .4f; private set
    /** How much the voice is voiced right now, 0..1: pitch shows only while there is a pitch to follow. */
    var voiced = 0f; private set
    /** Brightness: 1, or low while Live is on hold. */
    var dim = 1f; private set
    /** How far the voice's pitch pushes the smoke: up for a high voice, down for a low one. It overshoots a little, like a fluid. */
    var lift = 0f; private set
    private var liftSpeed = 0f
    /** How far the smoke has turned over inside its body, in radians: it turns while NiteLM thinks. */
    var turn = 0f; private set
    private var turning = 0f
    // Every session drifts its own way.
    private val phases = List(3) { random.nextFloat() * 100f }
    /** The bank's own slow sloshing, about -1..1: its height, its tilt and its bend. */
    val heave get() = wander(phases[0])
    val tilt get() = wander(phases[1])
    val bend get() = wander(phases[2])
    private fun wander(phase: Float) = .5f * sin(flow * .9f + phase) + .3f * sin(flow * 1.43f + 2.3f * phase) + .2f * sin(flow * 2.3f + 3.7f * phase)
    private var t = 0f
    private var level = 0f
    private var rest = .25f

    /**
     * [voice] is the raw sound level, 0..1, and [hz] its pitch (0 when unvoiced): the microphone's while listening, the
     * voice's own while speaking.
     */
    fun step(dt: Float, voice: Float, mood: LiveMood, hz: Float = 0f) {
        val d = dt.coerceIn(0f, .1f)
        t += d
        val held = mood == LiveMood.Held
        val heard = if (held) 0f else voice.coerceIn(0f, 1f)
        level += (heard - level) * ease(d, if (heard > level) 12f else 4f)
        val isVoiced = hz > 0f && !held
        // Fast enough to follow intonation within a syllable (~40 ms), smooth enough to hide one-frame octave slips.
        if (isVoiced) pitch += ((ln(hz / 80f) / ln(5f)).coerceIn(0f, 1f) - pitch) * ease(d, 22f)
        voiced += ((if (isVoiced) 1f else 0f) - voiced) * ease(d, if (isVoiced) 18f else 4f)
        // A slightly loose spring, in small steps so a slow frame cannot upset it.
        repeat(4) {
            liftSpeed += ((pitch - .4f) * voiced - lift) * 90f * d / 4 - liftSpeed * 11f * d / 4
            lift += liftSpeed * d / 4
        }
        turning += ((if (mood == LiveMood.Thinking) 1f else 0f) - turning) * ease(d, 2f)
        turn = (turn + d * 1.5f * turning) % (2 * PI.toFloat())
        // Back upright by the shorter way once it has thought.
        if (turning < .5f && mood != LiveMood.Thinking) turn += ((if (turn > PI) 2 * PI.toFloat() else 0f) - turn) * ease(d, 2.5f)
        rest += (mood.energy - rest) * ease(d, 3f)
        dim += ((if (held) HELD_DIM else 1f) - dim) * ease(d, 5f)
        val breath = if (held) 0f else .05f * sin(t * 1.6f)
        swell = (rest + breath + .75f * level).coerceIn(0f, 1f)
        flow += if (held) d * .12f else d * (.55f + .5f * rest + .7f * level + .9f * pitch * voiced)
        frame++
    }

    /** Reduced motion: a still picture per mood, and no clock. */
    fun still(mood: LiveMood) {
        swell = mood.energy
        dim = if (mood == LiveMood.Held) HELD_DIM else 1f
        frame++
    }

    private fun ease(dt: Float, rate: Float) = 1f - exp(-dt * rate)

    private companion object { const val HELD_DIM = .45f }
}

/** Steps [motion] while shown, at most 60 times a second: a faster display would only cost battery. */
@Composable
internal fun RunSmoke(motion: LiveMotion, mood: () -> LiveMood, key: Any?, reduced: Boolean, voice: () -> Pair<Float, Float>) {
    LaunchedEffect(motion, key, reduced) {
        if (reduced) return@LaunchedEffect
        var last = 0L
        while (true) withInfiniteAnimationFrameNanos { now ->
            if (now - last < 15_000_000L) return@withInfiniteAnimationFrameNanos
            val (level, hz) = voice()
            motion.step(if (last == 0L) 0f else (now - last) / 1e9f, level, mood(), hz)
            last = now
        }
    }
    if (reduced) { val still = mood(); LaunchedEffect(motion, still) { motion.still(still) } }
}

internal val StageBlack = Color(0xFF030509)

/**
 * Live's stage: one soft, matte body of smoke on a near-black screen, with a quiet light along the edge. The body drifts
 * and folds by itself, swells with the voice and rises with a higher pitch; the edge follows the same voice. [arrival] runs the light round
 * the edge as Live opens: 0 is dark, 1 is all the way round. [orb] places and moves the ball.
 */
@Composable
internal fun LiveStage(modifier: Modifier, tint: Tint, motion: LiveMotion, arrival: () -> Float = { 1f }, orb: Modifier = Modifier,
    simple: Boolean = simpleStage()) {
    Box(modifier.background(StageBlack), contentAlignment = Alignment.Center) {
        EdgeLight(Modifier.fillMaxSize(), tint, motion, arrival, simple)
        LiveOrb(orb, tint, motion, simple)
    }
}

/** Draws the content [n] times smaller and stretches it: soft light looks the same for a fraction of the work. */
private fun Modifier.coarse(n: Int) = layout { canvas, room ->
    val small = canvas.measure(Constraints.fixed((room.maxWidth + n - 1) / n, (room.maxHeight + n - 1) / n))
    layout(room.maxWidth, room.maxHeight) {
        small.placeWithLayer(0, 0) {
            scaleX = n.toFloat(); scaleY = n.toFloat()
            transformOrigin = TransformOrigin(0f, 0f)
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}

/** Light along the edge of the screen, following the display's own rounded corners. */
@Composable
private fun EdgeLight(modifier: Modifier, tint: Tint, motion: LiveMotion, arrival: () -> Float, simple: Boolean) {
    val view = LocalView.current
    val corner = remember(view) {
        if (Build.VERSION.SDK_INT >= 31) view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat() ?: 0f else 0f
    }
    val shader = if (!simple && Build.VERSION.SDK_INT >= 33) remember { RuntimeShader(NOISE + EDGE) } else null
    Box(modifier.clipToBounds()) {
        if (Build.VERSION.SDK_INT >= 33 && shader != null) Canvas(Modifier.coarse(3)) {
            motion.frame
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("unit", density / 3f)
            shader.setFloatUniform("corner", corner / 3f)
            shader.setFloatUniform("time", motion.flow)
            shader.setFloatUniform("level", motion.swell)
            shader.setFloatUniform("front", arrival() * 1.35f)
            shader.setFloatUniform("dim", motion.dim)
            shader.set("base", StageBlack)
            shader.set("glow", tint.glow)
            shader.set("deep", tint.deep)
            drawRect(ShaderBrush(shader))
        } else Canvas(Modifier.fillMaxSize()) {
            motion.frame
            // Older phones: the same run of light, as soft strokes.
            val radius = CornerRadius(corner)
            val whole = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, radius)) }
            val measure = PathMeasure().apply { setPath(whole, true) }
            // The outline starts at the top left; the light starts at the bottom centre.
            val start = size.width * 1.5f + size.height
            val reach = measure.length / 2 * arrival().coerceIn(0f, 1f)
            val lit = Path()
            for (from in listOf(start, start - reach)) {
                val a = (from + measure.length) % measure.length
                measure.getSegment(a, minOf(a + reach, measure.length), lit, true)
                if (a + reach > measure.length) measure.getSegment(0f, a + reach - measure.length, lit, true)
            }
            for ((wide, alpha) in listOf(44f to .06f, 36f to .07f, 28f to .08f, 20f to .10f, 12f to .14f, 5f to .4f)) drawPath(lit,
                (if (wide > 12f) tint.deep else tint.glow).copy(alpha = alpha * motion.dim * (.8f + .5f * motion.swell)), style = Stroke(wide * density))
        }
    }
}

/** How much of the orb's box the body takes at rest; the rest is room to move. */
internal const val ORB_FILL = .72f

/** The matte body of smoke. */
@Composable
internal fun LiveOrb(modifier: Modifier, tint: Tint, motion: LiveMotion, simple: Boolean = simpleStage()) {
    val shader = if (!simple && Build.VERSION.SDK_INT >= 33) remember { RuntimeShader(NOISE + ORB) } else null
    if (Build.VERSION.SDK_INT >= 33 && shader != null) Box(modifier) {
        Canvas(Modifier.coarse(2)) {
            motion.frame
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("fill", ORB_FILL)
            shader.setFloatUniform("time", motion.flow)
            shader.setFloatUniform("level", motion.swell)
            shader.setFloatUniform("lift", motion.lift)
            shader.setFloatUniform("slosh", motion.heave, motion.tilt, motion.bend)
            shader.setFloatUniform("turn", motion.turn)
            shader.setFloatUniform("dim", motion.dim)
            shader.set("base", StageBlack)
            shader.set("glow", tint.glow)
            shader.set("deep", tint.deep)
            drawRect(ShaderBrush(shader))
        }
    } else Canvas(modifier) {
        motion.frame
        val r = size.minDimension / 2 * ORB_FILL * (.9f + .1f * motion.swell)
        val middle = center - Offset(0f, r * .1f * motion.lift)
        val body = Path()
        for (i in 0..72) {
            val a = i * PI.toFloat() / 36
            val give = (.035f + .05f * motion.swell) * (sin(2 * a + motion.flow * .9f) + .6f * sin(3 * a - motion.flow * .7f + 1.7f))
            val at = middle + Offset(cos(a), sin(a)) * (r * (1f + give))
            if (i == 0) body.moveTo(at.x, at.y) else body.lineTo(at.x, at.y)
        }
        fun tone(k: Float) = lerp(StageBlack, lerp(tint.deep, tint.glow, k), .82f).copy(alpha = motion.dim)
        drawPath(body, Brush.verticalGradient(listOf(tone(.5f), tone(.12f)), middle.y - r, middle.y + r))
        clipPath(body) { rotate(motion.turn * 180f / PI.toFloat()) { puffs(tint, motion, middle, r) } }
    }
}

@Composable
private fun simpleStage(): Boolean {
    val context = LocalContext.current
    return remember { Build.VERSION.SDK_INT < 33 || context.getSystemService(ActivityManager::class.java).isLowRamDevice }
}

@RequiresApi(33)
private fun RuntimeShader.set(name: String, c: Color) = setFloatUniform(name, c.red, c.green, c.blue)

/** Slow folds in the body's tone, from a few wide soft puffs. */
private fun DrawScope.puffs(tint: Tint, motion: LiveMotion, middle: Offset, r: Float) {
    for (i in 0 until 6) {
        val a = i * 1.05f + motion.flow * (.11f + .02f * i)
        val at = middle + Offset(cos(a), sin(a * 1.3f + i)) * (r * .55f)
        val color = (if (i % 2 == 0) tint.glow else StageBlack).copy(alpha = .16f * motion.dim)
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), at, r * .8f), r * .8f, at)
    }
}

private const val NOISE = """
    float hash(float2 p) {
        float3 q = fract(float3(p.x, p.y, p.x) * float3(0.1031, 0.1030, 0.1031));
        q += dot(q, q.yzx + 33.33);
        return fract((q.x + q.y) * q.z);
    }
    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = p - i;
        float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
        return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
    }
    uniform float2 size;
    uniform float time;
    uniform float level;  // 0..1
    uniform float dim;
    uniform float3 base; uniform float3 glow; uniform float3 deep;
"""

/** The light starts at the bottom centre, runs up both sides, meets at the top and settles into a soft rim. */
private const val EDGE = """
    uniform float unit;   // pixels in a dp
    uniform float corner;
    uniform float front;
    half4 main(float2 coord) {
        float2 middle = 0.5 * size;
        float2 p = coord - middle;
        float2 q = abs(p) - middle + corner;
        float inside = max(0.0, corner - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0));
        if (inside > 150.0 * unit) return half4(half3(base), 1.0);
        // How far along the edge, 0 at the bottom centre and 1 at the top centre.
        float x = abs(p.x);
        float y = size.y - coord.y;
        float along = (middle.x + y + (x - middle.x) * mix(1.0, -1.0, smoothstep(0.25, 0.75, y / size.y))) / (size.x + size.y);
        float wave = noise(float2(p.x, p.y) / size.x * 3.2 + float2(0.5, 0.35) * time);
        float lit = smoothstep(0.0, 0.25, front - along);
        float run = (front - along - 0.03) / 0.075;
        float head = exp(-run * run);
        float wide = unit * (7.0 + 15.0 * wave + 13.0 * level + 16.0 * head);
        float soft = exp(-inside / wide);
        float core = exp(-inside / (1.5 * unit));
        float v = (lit * ((0.14 + 0.30 * wave + 0.10 * level) * soft + 0.10 * core) + head * (0.46 * soft + 0.16 * core)) * dim;
        float3 col = mix(base, deep, smoothstep(0.0, 0.42, v));
        col = mix(col, glow, 0.70 * smoothstep(0.18, 0.95, v));
        return half4(half3(col + (hash(coord) - 0.5) / 255.0), 1.0);
    }
"""

/** Lengths are in radii of the body, y up. The result is premultiplied. Nothing shines: only tone, never white. */
private const val ORB = """
    uniform float fill;
    uniform float lift;   // the voice's pitch: below 0 for a low voice, above for a high one
    uniform float3 slosh; // the body's own drift: height, tilt and bend
    uniform float turn;
    half4 main(float2 coord) {
        float radius = 0.5 * min(size.x, size.y) * fill;
        float2 p = (coord - 0.5 * size) / radius * float2(1.0, -1.0);
        // It leans and rises as a whole, a little taller with a high voice and flatter with a low one.
        p.y -= 0.12 * lift + 0.025 * slosh.x;
        p.x += 0.07 * slosh.y * p.y;
        p *= float2(1.0 + 0.14 * lift, 1.0 - 0.12 * lift);
        float r = length(p);
        float2 dir = p / max(r, 0.001);
        // No outline is ever quite still: a few wide, slow swells that never line up twice, deeper with the voice.
        float a2 = dir.x * dir.x - dir.y * dir.y; float b2 = 2.0 * dir.x * dir.y;
        float a3 = dir.x * (4.0 * dir.x * dir.x - 3.0); float b3 = dir.y * (3.0 - 4.0 * dir.y * dir.y);
        float swell = 0.55 * (a2 * sin(0.61 * time) + b2 * cos(0.47 * time + 1.0)) +
            0.45 * (a3 * sin(0.53 * time + 2.1) + b3 * cos(0.71 * time + 0.4));
        r /= 0.90 + 0.10 * level + (0.030 + 0.055 * level) * swell;
        float cover = 1.0 - smoothstep(0.90, 1.0, r);
        if (cover <= 0.0) return half4(0.0);
        r = min(r, 1.0);
        // Inside, layers drift against each other: the smoke folds and curls without streaming anywhere.
        float ca = cos(turn); float sa = sin(turn);
        float2 q = float2(ca * p.x - sa * p.y, sa * p.x + ca * p.y) * 0.62;
        float2 a = float2(noise(q + float2(0.13, -0.07) * time), noise(q + float2(5.2 - 0.10 * time, 1.3 + 0.09 * time))) - 0.5;
        float n = noise(q * 1.25 + 1.3 * a + 0.25 * slosh.z - float2(0.0, 0.06 * time)) - 0.5;
        // Light as it falls on felt or clay: broad, from above, with no spot where it gathers.
        float up = 0.5 + 0.5 * (0.62 * p.y - 0.16 * p.x + 0.42 * sqrt(1.0 - r * r));
        float tone = clamp(0.02 + 0.78 * up + (0.34 + 0.16 * level) * n, 0.0, 1.0);
        // The voice moves the body; it does not light it up. A fuller one is even a little dimmer.
        tone *= 1.0 - 0.14 * (level - 0.25);
        float3 col = mix(mix(base, deep, 0.45), mix(deep, glow, 0.62), smoothstep(0.05, 0.95, tone));
        col = mix(base, col, dim) + (hash(coord) - 0.5) / 255.0;
        return half4(half3(clamp(col, 0.0, 1.0) * cover), cover);
    }
"""
