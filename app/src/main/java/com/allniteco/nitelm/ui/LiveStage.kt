package com.allniteco.nitelm.ui

import android.app.ActivityManager
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/** What Live is doing, as the stage shows it. [energy] is how high the smoke stands without a voice. */
internal enum class LiveMood(val energy: Float) { Waiting(.15f), Listening(.25f), Hearing(.3f), Thinking(.4f), Speaking(.35f), Held(0f) }

/**
 * The smoke's motion, stepped once per frame: a clock and the smoothed level and pitch of the voice.
 * Only [frame] is snapshot state, so a step redraws the stage without recomposing anything.
 */
internal class LiveMotion {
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
        level += (heard - level) * ease(d, if (heard > level) 30f else 9f)
        val isVoiced = hz > 0f && !held
        // Fast enough to follow intonation within a syllable (~40 ms), smooth enough to hide one-frame octave slips.
        if (isVoiced) pitch += ((ln(hz / 80f) / ln(5f)).coerceIn(0f, 1f) - pitch) * ease(d, 22f)
        voiced += ((if (isVoiced) 1f else 0f) - voiced) * ease(d, if (isVoiced) 18f else 4f)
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
        while (true) withFrameNanos { now ->
            if (now - last < 15_000_000L) return@withFrameNanos
            val (level, hz) = voice()
            motion.step(if (last == 0L) 0f else (now - last) / 1e9f, level, mood(), hz)
            last = now
        }
    }
    if (reduced) { val still = mood(); LaunchedEffect(motion, still) { motion.still(still) } }
}

internal val StageBlack = Color(0xFF030509)

/** The smoke is so soft that a third of the pixels each way looks the same, at a ninth of the work. */
private const val COARSE = 3

/**
 * Live's stage: one bank of smoke resting on the bottom of a near-black screen. It swells with the voice's level; a higher
 * pitch lifts it and draws it finer. [closeUp] shows only the lower part, for a small preview. Android 13+ draws it with a
 * GPU shader; older or low-memory phones get a few drifting puffs.
 */
@Composable
internal fun Smoke(modifier: Modifier, tint: Tint, motion: LiveMotion, closeUp: Boolean = false, simple: Boolean = simpleSmoke()) {
    val shader = if (!simple && Build.VERSION.SDK_INT >= 33) remember { smokeShader() } else null
    val span = if (closeUp) .62f else 1f
    Box(modifier.clipToBounds().background(StageBlack)) {
        Canvas(Modifier.layout { canvas, room ->
            val small = canvas.measure(Constraints.fixed((room.maxWidth + COARSE - 1) / COARSE, (room.maxHeight + COARSE - 1) / COARSE))
            layout(room.maxWidth, room.maxHeight) {
                small.placeWithLayer(0, 0) {
                    scaleX = COARSE.toFloat(); scaleY = COARSE.toFloat()
                    transformOrigin = TransformOrigin(0f, 0f)
                    compositingStrategy = CompositingStrategy.Offscreen // drawn small, then stretched
                }
            }
        }) {
            motion.frame
            if (Build.VERSION.SDK_INT >= 33 && shader != null) {
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("span", span)
                shader.setFloatUniform("time", motion.flow)
                shader.setFloatUniform("level", motion.swell)
                shader.setFloatUniform("lift", (motion.pitch - .4f) * motion.voiced)
                shader.setFloatUniform("dim", motion.dim)
                shader.set("base", StageBlack)
                shader.set("glow", tint.glow)
                shader.set("deep", tint.deep)
                drawRect(ShaderBrush(shader))
            } else puffs(tint, motion, span)
        }
    }
}

@Composable
private fun simpleSmoke(): Boolean {
    val context = LocalContext.current
    return remember { Build.VERSION.SDK_INT < 33 || context.getSystemService(ActivityManager::class.java).isLowRamDevice }
}

@RequiresApi(33)
private fun RuntimeShader.set(name: String, c: Color) = setFloatUniform(name, c.red, c.green, c.blue)

/** The same bank of smoke, from overlapping soft puffs. */
private fun DrawScope.puffs(tint: Tint, motion: LiveMotion, span: Float) {
    val unit = size.height / span
    val top = .20f + .22f * motion.swell + .13f * (motion.pitch - .4f) * motion.voiced
    for (i in 0 until 9) {
        val drift = sin(motion.flow * (.21f + .03f * i) + i * 2.4f)
        val lit = i % 3 == 2
        val at = Offset(size.width * (i / 8f + .12f * drift), size.height - unit * top * (.35f + .5f * ((i * 5) % 9) / 8f + .08f * drift))
        val radius = unit * (if (lit) .16f else .24f) * (1f + .25f * motion.swell)
        val color = if (lit) tint.glow else tint.deep
        drawCircle(Brush.radialGradient(0f to color.copy(alpha = (if (lit) .5f else .6f) * motion.dim), .5f to color.copy(alpha = .22f * motion.dim),
            1f to Color.Transparent, center = at, radius = radius), radius, at)
    }
}

/** Heights and widths are in screen heights, y up from the bottom. */
@RequiresApi(33)
private fun smokeShader() = RuntimeShader("""
    uniform float2 size;
    uniform float span;
    uniform float time;
    uniform float level;  // 0..1
    uniform float lift;   // the voice's pitch: below 0 for a low voice, above for a high one
    uniform float dim;
    uniform float3 base; uniform float3 glow; uniform float3 deep;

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
    float2 turn(float2 p) { return float2(1.6 * p.x - 1.2 * p.y + 7.3, 1.2 * p.x + 1.6 * p.y + 3.1); }
    // Layered noise around 0.
    float cloud3(float2 p) {
        float v = 0.5 * noise(p); p = turn(p); v += 0.25 * noise(p); p = turn(p); v += 0.125 * noise(p);
        return v / 0.875 - 0.5;
    }
    float cloud4(float2 p) {
        float v = 0.5 * noise(p); p = turn(p); v += 0.25 * noise(p); p = turn(p); v += 0.125 * noise(p); p = turn(p); v += 0.0625 * noise(p);
        return v / 0.9375 - 0.5;
    }

    half4 main(float2 coord) {
        float x = (coord.x - 0.5 * size.x) / size.y * span;
        float y = (1.0 - coord.y / size.y) * span;
        if (y > 0.95) return half4(half3(base), 1.0);
        float2 q = float2(x, y * 0.8) * 2.7 * (1.0 + 0.35 * lift);
        float2 bend = float2(cloud3(q + float2(0.06, -0.10) * time), cloud3(q + float2(5.2 - 0.05 * time, 1.3 - 0.08 * time)));
        float n = cloud4(q * 1.35 + 1.3 * bend - float2(0.0, 0.20 * time));
        // One unbroken bank: its surface rolls slowly, and its edge frays.
        float top = 0.25 + 0.22 * level + 0.13 * lift + 0.09 * bend.x + 0.035 * sin(x * 6.0 + time * 0.5);
        float e = top - y + 0.26 * n * (0.45 + y);
        float crest = (e - 0.03) / 0.13;
        float d = smoothstep(-0.26, 0.24, e) * (0.34 + 0.18 * level) * (1.0 + 1.1 * n)
            + exp(-crest * crest) * (0.16 + 0.36 * level) * (1.0 + 1.5 * n);
        d = clamp(d * (0.45 + 0.55 * smoothstep(-0.02, 0.22, y)), 0.0, 1.2) * dim;
        float3 col = mix(base, deep, smoothstep(0.0, 0.42, d));
        col = mix(col, glow, 0.88 * smoothstep(0.15, 0.90, d));
        col = mix(col, mix(glow, float3(1.0), 0.72), 0.85 * smoothstep(0.48, 1.05, d));
        // A one-step dither, so soft dark gradients never band.
        return half4(half3(col + (hash(coord) - 0.5) / 255.0), 1.0);
    }
""")
