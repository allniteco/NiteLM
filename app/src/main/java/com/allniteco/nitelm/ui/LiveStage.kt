package com.allniteco.nitelm.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/** What Live is doing, as the stage shows it. [energy] sets how high and how busy the smoke is at rest. */
internal enum class LiveMood(val energy: Float) { Waiting(.15f), Listening(.3f), Hearing(.45f), Thinking(.5f), Speaking(.6f), Held(.06f) }

/**
 * The stage's motion, stepped once per frame by Live: a clock, the smoothed voice level and the companion's eased pose.
 * Only [frame] is snapshot state, so a step redraws the stage without recomposing anything.
 */
internal class LiveMotion {
    var frame by mutableIntStateOf(0); private set
    var t = 0f; private set
    /** The smoke's own clock: it runs faster with energy and with the voice. */
    var smokeT = 0f; private set
    var level = 0f; private set
    var lift = .2f; private set
    /** The voice's pitch on a log scale, 0 at 80 Hz and 1 at 400 Hz, held through unvoiced moments. */
    var pitch = .4f; private set
    /** How much the voice is voiced right now, 0..1: pitch shows in the smoke only while there is a pitch to follow. */
    var voiced = 0f; private set
    private var bob = 0f
    private var squash = 0f
    private var tilt = 0f
    private var lookX = 0f
    private var lookY = 0f
    private var glow = 0f
    private var sleep = 0f
    private var think = 0f
    private var talk = 0f
    var pose = CompanionPose.Still; private set

    /**
     * [voice] is the raw sound level, 0..1, and [hz] its pitch (0 when unvoiced): the microphone's while listening, the
     * voice's own while speaking.
     */
    fun step(dt: Float, voice: Float, mood: LiveMood, hz: Float = 0f) {
        val d = dt.coerceIn(0f, .1f)
        t += d
        level += (voice.coerceIn(0f, 1f) - level) * if (voice > level) .5f else .15f
        val isVoiced = hz > 0f && mood != LiveMood.Held
        // Fast enough to follow intonation within a syllable (~40 ms), smooth enough to hide one-frame octave slips.
        if (isVoiced) pitch += ((ln(hz / 80f) / ln(5f)).coerceIn(0f, 1f) - pitch) * ease(d, 22f)
        voiced += ((if (isVoiced) 1f else 0f) - voiced) * ease(d, if (isVoiced) 18f else 4f)
        val heard = if (mood == LiveMood.Held) 0f else level
        lift += (mood.energy + .55f * heard - lift) * ease(d, 3f)
        smokeT += d * (.18f + .5f * mood.energy + .9f * heard)
        val breath = sin(t * 1.6f)
        // Targets per mood; the pose eases toward them, so a change of state never jumps.
        var tBob = breath * .9f
        var tSquash = breath * .15f
        // At rest the companion sways a little and glances around now and then, as if it were looking about.
        var tTilt = 1.2f * sin(t * .5f)
        var tLookX = glance(t)
        var tLookY = 0f
        var tGlow = .1f
        var tTalk = 0f
        when (mood) {
            LiveMood.Waiting -> tBob = breath * .5f
            LiveMood.Listening -> tGlow = .1f + level
            LiveMood.Hearing -> {
                tBob = -1.5f + breath * .4f; tSquash = -.35f; tTilt = -3f - 2f * (pitch - .45f) * voiced; tLookX = 0f
                tLookY = -.15f - (pitch - .45f) * .6f * voiced; tGlow = .2f + level
            }
            LiveMood.Thinking -> { tBob = sin(t * 2.4f) * .8f; tTilt = 3.5f * sin(t * .9f); tLookX = 0f; tGlow = .5f + .4f * sin(t * 3f) }
            LiveMood.Speaking -> {
                tBob = -level * 4f + breath * .3f; tSquash = -level * .9f; tTilt = 1.5f * sin(t * 1.3f); tLookX = 0f
                tLookY = -(pitch - .45f) * .8f * voiced // the gaze lifts as the voice rises
                tGlow = level; tTalk = (level * 1.8f).coerceIn(0f, 1f)
            }
            LiveMood.Held -> { tBob = sin(t * .9f) * .5f; tSquash = 0f; tTilt = 0f; tLookX = 0f; tGlow = 0f }
        }
        val k = ease(d, 10f)
        bob += (tBob - bob) * k
        squash += (tSquash - squash) * k
        tilt += (tTilt - tilt) * ease(d, 4f)
        lookX += (tLookX - lookX) * ease(d, 6f)
        lookY += (tLookY - lookY) * ease(d, 5f)
        glow += (tGlow - glow) * ease(d, 12f)
        sleep += ((if (mood == LiveMood.Held) 1f else 0f) - sleep) * ease(d, 5f)
        think += ((if (mood == LiveMood.Thinking) 1f else 0f) - think) * ease(d, 6f)
        talk += (tTalk - talk) * ease(d, 22f)
        // A blink about every 4.3 s, 160 ms long, with a double blink every third time.
        val b = t % 4.3f
        val blink = when {
            b < .16f -> sin(b / .16f * PI.toFloat())
            (t / 4.3f).toInt() % 3 == 2 && b in .26f..<.42f -> sin((b - .26f) / .16f * PI.toFloat())
            else -> 0f
        }
        pose = CompanionPose(bob, squash, tilt, blink, lookX, lookY, sleep, think, talk, mood in Awake, glow, t)
        frame++
    }

    /** Reduced motion: a still pose per mood, and no clock. */
    fun still(mood: LiveMood) {
        lift = mood.energy
        pose = CompanionPose(sleep = if (mood == LiveMood.Held) 1f else 0f, think = if (mood == LiveMood.Thinking) 1f else 0f,
            glow = if (mood == LiveMood.Held) 0f else .3f, awake = mood in Awake)
        frame++
    }

    /** Short glances left and right, held for a moment, about every seven seconds. */
    private fun glance(t: Float): Float {
        val c = t % 7f
        val side = if ((t / 7f).toInt() % 2 == 0) .7f else -.7f
        return when {
            c < 4.6f -> 0f
            c < 5.0f -> side * (c - 4.6f) / .4f
            c < 6.2f -> side
            c < 6.6f -> side * (6.6f - c) / .4f
            else -> 0f
        }
    }

    private fun ease(dt: Float, rate: Float) = 1f - exp(-dt * rate)

    private companion object { val Awake = setOf(LiveMood.Listening, LiveMood.Hearing, LiveMood.Thinking, LiveMood.Speaking) }
}

/** The stage behind Live: near-black or the app background, washed faintly with the companion's colour. */
internal fun stageColor(companion: VoiceCompanion, dark: Boolean, background: Color) =
    if (dark) lerp(Color(0xFF05060B), companion.tint, .08f) else lerp(background, companion.tint, .07f)

/**
 * Live's smoke: soft fluid rising from the bottom edge, in NiteLM blue blended with the companion's accent. Its height
 * and pace follow [motion] (state and the real voice level). Android 13+ draws it with a GPU shader; older or
 * low-memory devices get a few drifting soft gradients instead.
 */
@Composable
internal fun LiveSmoke(modifier: Modifier, companion: VoiceCompanion, motion: LiveMotion, dark: Boolean, simple: Boolean) {
    val shader = if (!simple && Build.VERSION.SDK_INT >= 33) remember { smokeShader() } else null
    // The smoke takes the companion's colour: its tint swirled with a lighter shade of it, so it never turns muddy.
    val a = if (dark) companion.tint else lerp(companion.tint, Color.White, .2f)
    val b = lerp(companion.tint, Color.White, if (dark) .35f else .5f)
    Canvas(modifier.graphicsLayer()) {
        motion.frame
        val top = size.height * .3f
        if (Build.VERSION.SDK_INT >= 33 && shader != null) {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("time", motion.smokeT)
            shader.setFloatUniform("lift", motion.lift.coerceIn(0f, 1.2f))
            shader.setFloatUniform("pitch", motion.pitch)
            shader.setFloatUniform("voiced", motion.voiced)
            shader.setFloatUniform("c1", a.red, a.green, a.blue)
            shader.setFloatUniform("c2", b.red, b.green, b.blue)
            shader.setFloatUniform("strength", if (dark) .9f else .62f)
            drawRect(ShaderBrush(shader), Offset(0f, top), Size(size.width, size.height - top))
        } else {
            val t = motion.smokeT
            val reach = size.height * (.16f + .2f * motion.lift + .1f * (motion.pitch - .4f) * motion.voiced)
            val alpha = if (dark) .55f else .4f
            listOf(Triple(.25f, a, 0f), Triple(.7f, b, 2.1f), Triple(.5f, a, 4.2f)).forEach { (x, color, offset) ->
                val c = Offset(size.width * (x + .08f * sin(t + offset)), size.height + reach * .15f)
                val r = reach * (1.1f + .15f * sin(t * 1.3f + offset))
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), c, r), r, c)
            }
        }
    }
}

/** The companion on Live's stage, posed every frame by [motion]. */
@Composable
internal fun LiveCompanion(modifier: Modifier, companion: VoiceCompanion, motion: LiveMotion) {
    val dark = LocalDarkAppearance.current
    Box(modifier) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) { motion.frame; drawCompanionShadow(motion.pose, dark) }
        // The pose (bob, tilt, squash) is applied by the layer, not the canvas, so the drawing inside keeps the same
        // coordinates every frame and the renderer can reuse its cached path masks. Offscreen keeps them in layer space.
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            motion.frame
            val p = motion.pose
            val unit = size.minDimension / 100f
            val q = p.squash.coerceIn(-1f, 1f) * .05f
            translationY = (p.bob + 3f * p.sleep) * unit
            rotationZ = p.tilt
            scaleX = 1f + q; scaleY = 1f - q
            transformOrigin = TransformOrigin(.5f, (size.height / 2f + 36f * unit) / size.height)
            compositingStrategy = CompositingStrategy.Offscreen
        }) {
            motion.frame
            drawCompanionBody(companion, motion.pose)
        }
    }
}

/**
 * Value-noise fbm, domain-warped twice and drifting upward. Density is full at the bottom and fades out above a ragged
 * edge whose height is [lift]; the two colours mix with the warp, so the smoke has depth without any glow.
 */
@RequiresApi(33)
private fun smokeShader() = RuntimeShader("""
    uniform float2 size;
    uniform float time;
    uniform float lift;
    uniform float3 c1;
    uniform float3 c2;
    uniform float strength;
    uniform float pitch;   // 0..1, log scale from 80 to 400 Hz
    uniform float voiced;  // 0..1

    // Domain-warped sines: a perfectly smooth field (no hashed noise cells), cheap on any GPU.
    float2 warp(float2 p, float t) {
        p += 0.42 * float2(sin(p.y * 1.7 + t * 0.9), sin(p.x * 1.9 - t * 0.7));
        p += 0.26 * float2(sin(p.y * 2.9 - t * 1.1 + 1.3), sin(p.x * 2.3 + t * 0.8 + 2.1));
        p += 0.14 * float2(sin(p.y * 4.7 + t * 1.4 + 0.4), sin(p.x * 4.1 - t * 1.2 + 3.3));
        return p;
    }

    half4 main(float2 coord) {
        float2 uv = coord / size;
        float h = 1.0 - uv.y;                      // 0 at the bottom edge
        // A higher voice packs the swirls tighter; a low one broadens them.
        float grain = mix(1.0, 0.75 + 0.7 * pitch, voiced);
        float2 p = float2(uv.x * size.x / size.y * 3.0 * grain, h * 3.2 * grain - time * 0.55);
        float2 q = warp(p, time);
        float f = 0.5 + 0.25 * (sin(q.x * 1.3 + time * 0.4) + sin(q.y * 1.6 - time * 0.6 + q.x * 0.7));

        // The voice's pitch shapes the plume: a higher voice lifts it and packs more ripples along its crest.
        float top = 0.17 + 0.24 * lift + 0.16 * (pitch - 0.4) * voiced;
        float ripples = 1.0 + 2.0 * pitch;
        float crest = 0.02 * voiced * sin(uv.x * ripples * 6.2832 + time * 1.8);
        float edge = h + (0.5 - f) * 0.2 - top + crest;
        float density = 1.0 - smoothstep(-top * 0.9, 0.06, edge);
        density *= 0.55 + 0.6 * f;
        // Fuller in the middle, so the smoke gathers under the controls rather than at the corners.
        density *= mix(0.6, 1.0, 1.0 - abs(uv.x - 0.5) * 1.3);
        // The layer starts 70% up the screen; fade out before it so the tallest plume never shows a straight edge.
        density *= 1.0 - smoothstep(0.5, 0.68, h);

        float m = clamp(0.5 + 0.5 * sin(q.x * 0.9 - q.y * 0.6 + time * 0.3) + (uv.x - 0.5) * 0.6 + (pitch - 0.45) * 0.8 * voiced, 0.0, 1.0);
        float3 col = mix(c1, c2, m);
        float a = clamp(density, 0.0, 1.0) * strength;
        // A one-step dither, so soft dark gradients never band.
        float dither = (fract(sin(dot(coord, float2(12.9898, 78.233))) * 43758.5453) - 0.5) / 255.0;
        return half4(half3(col * a + dither), half(a + dither));
    }
""")
