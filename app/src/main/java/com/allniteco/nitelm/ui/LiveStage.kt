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
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import kotlin.math.PI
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
    /** How far the smoke has tumbled round inside the glass, in radians: it turns while NiteLM thinks. */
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
 * Live's stage: a ball of glass with smoke inside, on a near-black screen whose edge glows. The smoke sloshes by itself,
 * swells with the voice and is lifted by a higher pitch; the edge follows the same voice. [arrival] runs the light round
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

/** How much of the orb's box the glass itself takes; the rest is for its halo. */
internal const val ORB_FILL = .72f

/** The ball of glass with smoke inside. */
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
        val radius = size.minDimension / 2 * ORB_FILL * (.97f + .06f * motion.swell)
        drawCircle(Brush.radialGradient(.7f to tint.deep.copy(alpha = .5f * motion.dim), 1f to Color.Transparent, center = center, radius = radius * 1.35f), radius * 1.35f)
        val glass = Path().apply { addOval(Rect(center, radius)) }
        clipPath(glass) {
            drawRect(StageBlack)
            rotate(motion.turn * 180f / PI.toFloat()) { puffs(tint, motion, center, radius) }
            drawCircle(Brush.radialGradient(.72f to Color.Transparent, 1f to tint.glow.copy(alpha = .5f * motion.dim), center = center, radius = radius), radius)
        }
        drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = .28f * motion.dim), 1f to Color.Transparent,
            center = center - Offset(radius * .38f, radius * .55f), radius = radius * .4f), radius * .4f, center - Offset(radius * .38f, radius * .55f))
    }
}

@Composable
private fun simpleStage(): Boolean {
    val context = LocalContext.current
    return remember { Build.VERSION.SDK_INT < 33 || context.getSystemService(ActivityManager::class.java).isLowRamDevice }
}

@RequiresApi(33)
private fun RuntimeShader.set(name: String, c: Color) = setFloatUniform(name, c.red, c.green, c.blue)

/** The same smoke, from overlapping soft puffs. */
private fun DrawScope.puffs(tint: Tint, motion: LiveMotion, middle: Offset, r: Float) {
    val top = .75f + .3f * motion.swell + .5f * motion.lift + .12f * motion.heave
    for (i in 0 until 9) {
        val drift = sin(motion.flow * (.21f + .03f * i) + i * 2.4f)
        val lit = i % 3 == 2
        val across = i / 4f - 1f
        val at = Offset(middle.x + r * (across + .2f * drift), middle.y + r - r * (top + across * .25f * motion.tilt) * (.35f + .5f * ((i * 5) % 9) / 8f + .1f * drift))
        val radius = r * (if (lit) .5f else .75f) * (1f + .2f * motion.swell)
        val color = if (lit) tint.glow else tint.deep
        drawCircle(Brush.radialGradient(0f to color.copy(alpha = (if (lit) .5f else .6f) * motion.dim), .5f to color.copy(alpha = .22f * motion.dim),
            1f to Color.Transparent, center = at, radius = radius), radius, at)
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
    float2 turned(float2 p) { return float2(1.6 * p.x - 1.2 * p.y + 7.3, 1.2 * p.x + 1.6 * p.y + 3.1); }
    // Layered noise around 0.
    float cloud2(float2 p) { return (0.5 * noise(p) + 0.25 * noise(turned(p))) / 0.75 - 0.5; }
    float cloud3(float2 p) {
        float v = 0.5 * noise(p); p = turned(p); v += 0.25 * noise(p); p = turned(p); v += 0.125 * noise(p);
        return v / 0.875 - 0.5;
    }
    float cloud4(float2 p) {
        float v = 0.5 * noise(p); p = turned(p); v += 0.25 * noise(p); p = turned(p); v += 0.125 * noise(p); p = turned(p); v += 0.0625 * noise(p);
        return v / 0.9375 - 0.5;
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
        float v = (lit * ((0.20 + 0.40 * wave + 0.10 * level) * soft + 0.34 * core) + head * (0.62 * soft + 0.5 * core)) * dim;
        float3 col = mix(base, deep, smoothstep(0.0, 0.42, v));
        col = mix(col, glow, 0.86 * smoothstep(0.18, 0.95, v));
        col = mix(col, mix(glow, float3(1.0), 0.7), 0.8 * smoothstep(0.65, 1.2, v));
        return half4(half3(col + (hash(coord) - 0.5) / 255.0), 1.0);
    }
"""

/** Lengths are in radii of the ball, y up. The result is premultiplied, so the halo only adds light. */
private const val ORB = """
    uniform float fill;
    uniform float lift;   // the voice's pitch: below 0 for a low voice, above for a high one
    uniform float3 slosh; // the smoke's height, tilt and bend
    uniform float turn;
    half4 main(float2 coord) {
        float radius = 0.5 * min(size.x, size.y) * fill;
        float2 p = (coord - 0.5 * size) / radius * float2(1.0, -1.0);
        float r = length(p);
        float2 dir = p / max(r, 0.001);
        // The skin of the glass gives a little with the voice, like a drop of liquid.
        r /= 0.97 + 0.05 * level + (0.02 + 0.055 * level) * (noise(dir * 1.3 + float2(0.6, -0.5) * time + 5.0) - 0.5);
        float cover = 1.0 - smoothstep(1.0 - 1.6 / radius, 1.0, r);
        float halo = r > 1.0 ? exp(-(r - 1.0) * 6.0) * (0.20 + 0.16 * level) * (1.0 - smoothstep(1.05, 1.36, r)) * dim : 0.0;
        if (cover <= 0.0) return half4(half3(mix(deep, glow, 0.35) * halo), 0.0);
        r = min(r, 1.0);
        float z = sqrt(1.0 - r * r);
        // Thick glass bends what is behind it more towards the edge.
        float2 g = dir * r * (0.78 + 0.34 * r * r);
        float ca = cos(turn); float sa = sin(turn);
        g = float2(ca * g.x - sa * g.y, sa * g.x + ca * g.y);
        float x = g.x * 0.30;
        float y = (g.y + 1.0) * 0.30;
        // One unbroken bank that heaves, tilts and bends; the haze is carried along by its surface.
        float top = 0.27 + 0.12 * level + 0.24 * lift + 0.055 * slosh.x + 0.42 * x * slosh.y + 1.2 * x * x * slosh.z;
        float2 q = float2(x * 3.4, (y - 0.6 * (top - 0.27)) * 3.0);
        // Layers that drift against each other: the smoke folds and curls without streaming anywhere.
        float2 a = float2(cloud3(q + float2(0.10, -0.05) * time), cloud3(q + float2(5.2 - 0.08 * time, 1.3 + 0.07 * time)));
        q += 1.1 * a;
        float2 c = float2(cloud2(q * 2.1 + float2(9.1 - 0.13 * time, 2.7 + 0.06 * time)), cloud2(q * 2.1 + float2(3.3 + 0.09 * time, 7.9 - 0.12 * time)));
        float n = cloud4(q * 1.5 + 0.9 * c - float2(0.0, 0.04 * time));
        float e = top - y + 0.30 * n * (0.40 + y) + 0.07 * a.x;
        float crest = (e - 0.04) / 0.12;
        // The voice moves the smoke; it does not light it up. Fuller smoke is even a little dimmer, so the screen stays as bright.
        float d = 0.42 * smoothstep(-0.20, 0.20, e) * (1.0 + 1.1 * n) + 0.36 * exp(-crest * crest) * (1.0 + 1.6 * n);
        d = clamp(d * (1.0 - 0.36 * (level - 0.25)), 0.0, 1.1) * dim;
        float3 col = mix(base, deep, smoothstep(0.0, 0.42, d));
        col = mix(col, glow, 0.84 * smoothstep(0.15, 0.95, d));
        col = mix(col, mix(glow, float3(1.0), 0.6), 0.6 * smoothstep(0.55, 1.1, d));
        // The glass: light gathers at its edge, most where it leaves at the lower right, and a thin shine sits on its shoulder.
        float edge = pow(1.0 - z, 2.6);
        float side = 0.45 + 0.55 * smoothstep(-0.6, 1.0, dot(dir, float2(0.45, -0.89))) + 0.35 * smoothstep(0.5, 1.0, dot(dir, float2(-0.5, 0.87)));
        col += mix(glow, float3(1.0), 0.35 * edge) * edge * 0.62 * side * dim;
        float ring = (r - 0.885) / 0.035;
        float shoulder = smoothstep(0.80, 1.0, dot(dir, float2(-0.56, 0.83)));
        col += mix(glow, float3(1.0), 0.75) * (0.42 * exp(-ring * ring) + 0.10 * smoothstep(0.35, 0.95, r)) * shoulder * dim;
        col += (hash(coord) - 0.5) / 255.0;
        return half4(half3(clamp(col, 0.0, 1.0) * cover), cover);
    }
"""
