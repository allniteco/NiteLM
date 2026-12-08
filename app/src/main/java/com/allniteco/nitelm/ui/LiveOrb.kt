package com.allniteco.nitelm.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.cos
import kotlin.math.sin

/** The orb's colour, chosen in Settings: Apple's system colours, in their dark and light appearance variants. */
internal enum class OrbTint(val dark: Color, val light: Color) {
    Blue(Color(0xFF0A84FF), Color(0xFF007AFF)),
    Indigo(Color(0xFF5E5CE6), Color(0xFF5856D6)),
    Purple(Color(0xFFBF5AF2), Color(0xFFAF52DE)),
    Pink(Color(0xFFFF375F), Color(0xFFFF2D55)),
    Orange(Color(0xFFFF9F0A), Color(0xFFFF9500)),
    Green(Color(0xFF30D158), Color(0xFF34C759)),
    Teal(Color(0xFF40C8E0), Color(0xFF30B0C7));

    companion object { fun named(name: String) = entries.firstOrNull { it.name == name } ?: Blue }
}

internal enum class OrbMood(val energy: Float) { Resting(.1f), Listening(.35f), Thinking(.55f), Speaking(.8f) }

/**
 * NiteLM Live's voice orb: a sphere of slowly swirling fluid in one colour ([tint], blue unless changed in Settings),
 * white at the top and deepening below. It drifts at rest, stirs and breathes while it thinks, and swirls faster and swells with your
 * voice as it listens and with its own as it speaks. [level] is the sound level, 0..1, read every frame. With reduced
 * motion the fluid stands still and only the size follows the voice. Android 13+ draws it with a GPU shader; older
 * versions get a simpler drawn orb in the same colour.
 */
@Composable
internal fun LiveOrb(modifier: Modifier, mood: OrbMood, level: () -> Float, reducedMotion: Boolean,
    tint: OrbTint = OrbTint.Blue) {
    val dark = LocalDarkAppearance.current
    val energy by animateFloatAsState(mood.energy, tween(700), label = "orb energy")
    val currentLevel by rememberUpdatedState(level)
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        var last = 0L
        // Integrated, so the fluid speeds up and slows down smoothly as the mood and the voice change.
        while (true) withFrameNanos { now ->
            if (last != 0L) phase += (now - last) / 1e9f * (.6f + .9f * energy + 1.8f * currentLevel())
            last = now
        }
    }
    val color = if (dark) tint.dark else tint.light
    val shader = if (Build.VERSION.SDK_INT >= 33) remember { fluidShader() } else null
    Canvas(modifier.aspectRatio(1f)) {
        val l = currentLevel().coerceIn(0f, 1f)
        val breath = if (mood == OrbMood.Thinking && !reducedMotion) .02f * sin(phase * 2.2f) else 0f
        val r = size.minDimension / 2 * (.84f + .1f * l + breath)
        // A soft glow in the orb's colour, a little stronger with the voice.
        val glow = r * (1.16f + .1f * l)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = (if (dark) .28f else .16f) * (.5f + energy + l)),
            Color.Transparent), center, glow), glow, center)
        if (Build.VERSION.SDK_INT >= 33 && shader != null) drawFluid(shader, r, phase, l, energy, dark, color)
        else drawClouds(r, phase, l, energy, dark, color)
        // A hairline rim, so the white top still reads as a sphere on a light background.
        drawCircle(if (dark) Color.White.copy(alpha = .14f) else Color.Black.copy(alpha = .07f), r, center,
            style = Stroke(1f * density))
    }
}

@RequiresApi(33)
private fun DrawScope.drawFluid(shader: RuntimeShader, r: Float, phase: Float, level: Float, energy: Float, dark: Boolean,
    color: Color) {
    shader.setFloatUniform("origin", center.x - r, center.y - r)
    shader.setFloatUniform("diameter", 2 * r)
    shader.setFloatUniform("time", phase)
    shader.setFloatUniform("level", level)
    shader.setFloatUniform("energy", energy)
    shader.setFloatUniform("dark", if (dark) 1f else 0f)
    shader.setFloatUniform("tint", color.red, color.green, color.blue)
    drawCircle(ShaderBrush(shader), r, center)
}

/**
 * The fluid: two layers of value noise warp each other (domain warping) and drift on slow sine paths. Height sets the
 * tone: white at the top, a light wash of the colour in the middle and the full colour at the bottom.
 */
@RequiresApi(33)
private fun fluidShader() = RuntimeShader("""
    uniform float2 origin;
    uniform float diameter;
    uniform float time;
    uniform float level;
    uniform float energy;
    uniform float dark;
    uniform float3 tint;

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
        float a = 0.6;
        for (int i = 0; i < 4; i++) {
            v += a * noise(p);
            p *= 2.0;
            a *= 0.5;
        }
        return v;
    }

    half4 main(float2 coord) {
        float2 uv = (coord - origin) / diameter;   // 0..1 across the orb, y down
        float t = time * 0.22;
        float2 drift = float2(sin(t) + 0.6 * sin(t * 1.7 + 1.3), cos(t * 0.8) + 0.6 * cos(t * 1.3 + 2.1));
        float2 p = float2(uv.x * 1.8, 1.0 - uv.y) + drift * 0.7;
        float2 q = float2(fbm(p + drift), fbm(p + float2(3.2, 1.5) - drift));
        float f = fbm(p + 1.2 * q);

        // Tone: white above, deep below; the swirl reaches higher when the orb is stirred or hears a voice.
        float anchor = smoothstep(0.0, 0.3, 1.0 - uv.y);
        float stir = 0.8 + 0.35 * energy + 0.5 * level;
        float shade = clamp(uv.y - 0.06 * level + (f - 0.5) * stir * anchor, 0.0, 1.0);

        // One colour: the deep tone darkens and brightens a little with the swirl, so it still reads as moving fluid.
        float3 deep = clamp(tint * (0.8 + 0.25 * q.y), 0.0, 1.0);
        float3 white = float3(0.99, 1.0, 1.0);
        float3 light = mix(white, tint, 0.45);

        float3 col = white;
        col = mix(col, light, smoothstep(0.26, 0.5, shade));
        col = mix(col, deep, smoothstep(0.56, 0.88, shade));

        // Volume: a gentle falloff toward the rim, a little deeper in the dark appearance. It shades the colour, not
        // the white, so the top stays bright instead of turning grey.
        float d = distance(uv, float2(0.5)) * 2.0;
        col *= 1.0 - (0.06 + 0.06 * dark) * smoothstep(0.55, 1.0, d) * smoothstep(0.2, 0.7, shade);
        // Anti-aliased edge, about one pixel wide.
        float edge = 1.0 - smoothstep(1.0 - 2.0 / diameter, 1.0, d);
        return half4(half3(col * edge), half(edge));
    }
""")

/** Before Android 13: soft clouds of the colour under a white wash, drawn without a shader. */
private fun DrawScope.drawClouds(r: Float, phase: Float, level: Float, energy: Float, dark: Boolean, color: Color) {
    clipPath(Path().apply { addOval(Rect(center, r)) }) {
        drawCircle(Color(0xFFFCFEFF), r, center)
        val spread = r * (.3f + .15f * energy + .1f * level)
        for (i in 0..3) {
            val a = phase * (.5f + .15f * i) + i * 1.57f
            // Kept to the lower part, so the top stays light as in the shader version.
            val at = center + Offset(cos(a) * spread, r * .3f + sin(a * 1.3f + i) * spread * .6f)
            val radius = r * (.7f + .15f * level)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .85f), color.copy(alpha = 0f)), at, radius), radius, at)
        }
        drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = .9f), Color.Transparent),
            center.y - r, center.y + r * .1f), r, center)
        drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = if (dark) .12f else .06f)),
            center, r), r, center)
    }
}
