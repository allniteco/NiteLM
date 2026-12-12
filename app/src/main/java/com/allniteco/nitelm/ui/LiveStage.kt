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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.exp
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
    private var bob = 0f
    private var squash = 0f
    private var lookX = 0f
    private var lookY = 0f
    private var glow = 0f
    var pose = CompanionPose.Still; private set

    /** [voice] is the raw sound level, 0..1: the microphone's while listening, the voice's own while speaking. */
    fun step(dt: Float, voice: Float, mood: LiveMood) {
        val d = dt.coerceIn(0f, .1f)
        t += d
        level += (voice.coerceIn(0f, 1f) - level) * if (voice > level) .5f else .15f
        val heard = if (mood == LiveMood.Held) 0f else level
        lift += (mood.energy + .55f * heard - lift) * ease(d, 3f)
        smokeT += d * (.18f + .5f * mood.energy + .9f * heard)
        val breath = sin(t * 1.6f)
        // Targets per mood; the pose eases toward them, so a change of state never jumps.
        var tBob = breath * .9f
        var tSquash = breath * .15f
        var tLookX = 0f
        var tLookY = 0f
        var tGlow = .1f
        when (mood) {
            LiveMood.Waiting -> tBob = breath * .5f
            LiveMood.Listening -> tGlow = .1f + level
            LiveMood.Hearing -> { tBob = -1.5f + breath * .4f; tSquash = -.35f; tLookY = -.15f; tGlow = .2f + level }
            LiveMood.Thinking -> { tBob = sin(t * 2.4f) * .8f; tLookX = sin(t * .9f) * .7f; tLookY = -.85f; tGlow = .5f + .4f * sin(t * 3f) }
            LiveMood.Speaking -> { tBob = -level * 4.5f + breath * .3f; tSquash = -level * 1f; tGlow = level }
            LiveMood.Held -> { tBob = sin(t * .9f) * .5f; tSquash = 0f; tGlow = 0f }
        }
        val k = ease(d, 10f)
        bob += (tBob - bob) * k
        squash += (tSquash - squash) * k
        lookX += (tLookX - lookX) * ease(d, 5f)
        lookY += (tLookY - lookY) * ease(d, 5f)
        glow += (tGlow - glow) * ease(d, 12f)
        // A blink about every 4.3 s, 160 ms long, never while held (the eyes are closed).
        val b = t % 4.3f
        val blink = if (b < .16f) sin(b / .16f * PI.toFloat()) else 0f
        pose = CompanionPose(bob, squash, blink, lookX, lookY, mood == LiveMood.Held, glow, t)
        frame++
    }

    /** Reduced motion: a still pose per mood, and no clock. */
    fun still(mood: LiveMood) {
        lift = mood.energy
        pose = CompanionPose(rest = mood == LiveMood.Held, lookY = if (mood == LiveMood.Thinking) -.85f else 0f,
            glow = if (mood == LiveMood.Held) 0f else .3f)
        frame++
    }

    private fun ease(dt: Float, rate: Float) = 1f - exp(-dt * rate)
}

/** NiteLM's night blue and violet, which every companion's smoke shares with the companion's own accent. */
private val NiteBlue = Color(0xFF4A68F2)
private val NiteViolet = Color(0xFF8C7BF5)

/**
 * Live's smoke: soft fluid rising from the bottom edge, in NiteLM blue blended with the companion's accent. Its height
 * and pace follow [motion] (state and the real voice level). Android 13+ draws it with a GPU shader; older or
 * low-memory devices get a few drifting soft gradients instead.
 */
@Composable
internal fun LiveSmoke(modifier: Modifier, companion: VoiceCompanion, motion: LiveMotion, dark: Boolean, simple: Boolean) {
    val shader = if (!simple && Build.VERSION.SDK_INT >= 33) remember { smokeShader() } else null
    val warm = lerp(companion.accent, NiteViolet, .4f)
    val a = if (dark) NiteBlue else lerp(NiteBlue, Color.White, .3f)
    val b = if (dark) warm else lerp(warm, Color.White, .3f)
    Canvas(modifier) {
        motion.frame
        val top = size.height * .3f
        if (Build.VERSION.SDK_INT >= 33 && shader != null) {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("time", motion.smokeT)
            shader.setFloatUniform("lift", motion.lift.coerceIn(0f, 1.2f))
            shader.setFloatUniform("c1", a.red, a.green, a.blue)
            shader.setFloatUniform("c2", b.red, b.green, b.blue)
            shader.setFloatUniform("strength", if (dark) .9f else .62f)
            drawRect(ShaderBrush(shader), Offset(0f, top), Size(size.width, size.height - top))
        } else {
            val t = motion.smokeT
            val reach = size.height * (.16f + .2f * motion.lift)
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
    Canvas(modifier) {
        motion.frame
        drawCompanion(companion, motion.pose, dark)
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

    float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453123); }

    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x),
                   mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
    }

    float fbm(float2 p) {
        float v = 0.0;
        float a = 0.55;
        for (int i = 0; i < 3; i++) {
            v += a * noise(p);
            p = p * 2.03 + float2(1.7, 9.2);
            a *= 0.5;
        }
        return v;
    }

    half4 main(float2 coord) {
        float2 uv = coord / size;
        float h = 1.0 - uv.y;                       // 0 at the bottom edge
        float2 p = float2(uv.x * size.x / size.y * 2.4, h * 2.8);
        float t = time;
        float2 q = float2(fbm(p + float2(0.0, -t * 0.6)), fbm(p + float2(5.2, 1.3) + float2(t * 0.15, -t * 0.45)));
        float f = fbm(p * 1.1 + 1.6 * q + float2(t * 0.07, -t * 0.3));

        float top = 0.16 + 0.24 * lift;             // plume height, as a share of the screen
        float edge = h + (0.5 - f) * 0.22 - top;
        float density = 1.0 - smoothstep(-top * 0.85, 0.05, edge);
        density *= 0.5 + 0.7 * f;
        // Fuller in the middle, so the smoke gathers under the controls rather than at the corners.
        density *= mix(0.62, 1.0, 1.0 - abs(uv.x - 0.5) * 1.3);

        float3 col = mix(c1, c2, clamp(q.x * 1.4 - 0.2 + (uv.x - 0.5) * 0.7, 0.0, 1.0));
        float a = clamp(density, 0.0, 1.0) * strength;
        return half4(half3(col * a), half(a));
    }
""")
