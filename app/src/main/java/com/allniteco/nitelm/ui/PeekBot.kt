package com.allniteco.nitelm.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.util.Calendar
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Mood { Neutral, Happy, Wink, Sleepy, Surprised, Love }

/**
 * The Peek face from the app icon, alive on the home screen: it breathes and blinks, its eyes roll with the
 * phone's tilt, it looks down at the composer while you type, and it shows a feeling now and then or when tapped.
 */
@Composable
internal fun PeekBot(modifier: Modifier, typing: Boolean, reducedMotion: Boolean) {
    val dark = LocalDarkAppearance.current
    val ink = if (dark) Color.White else Color.Black
    val cut = MaterialTheme.colorScheme.background
    var mood by remember { mutableStateOf(Mood.Neutral) }
    val look = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val glance = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val tilt = remember { Animatable(0f) }
    val blink = remember { Animatable(1f) }
    val squash = remember { Animatable(1f) }
    val hop = remember { Animatable(0f) }
    val appear = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val breath = if (reducedMotion) remember { mutableStateOf(0f) } else rememberInfiniteTransition(label = "breath")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    val scope = rememberCoroutineScope()
    val typingNow by rememberUpdatedState(typing)
    var reaction by remember { mutableStateOf<Job?>(null) }

    suspend fun bounce() {
        squash.animateTo(.86f, tween(90))
        scope.launch { squash.animateTo(1f, spring(.35f, 420f)) }
        hop.animateTo(-.13f, tween(170, easing = FastOutSlowInEasing))
        hop.animateTo(0f, spring(.45f, 520f))
    }
    fun feel(next: Mood, hold: Long, jump: Boolean = false) {
        if (reducedMotion) return
        reaction?.cancel()
        reaction = scope.launch {
            mood = next
            if (jump) bounce()
            delay(hold)
            mood = Mood.Neutral
        }
    }

    if (!reducedMotion) {
        LaunchedEffect(Unit) {
            appear.animateTo(1f, spring(.42f, 260f))
            feel(Mood.Happy, 1300, jump = true)
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2400, 5200))
                if (mood != Mood.Neutral) continue
                repeat(if (Random.nextInt(4) == 0) 2 else 1) {
                    blink.animateTo(.06f, tween(70))
                    blink.animateTo(1f, tween(120))
                }
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(7000, 12000))
                if (mood != Mood.Neutral || typingNow) continue
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                when (if (hour >= 23 || hour < 5) Random.nextInt(4) else Random.nextInt(3)) {
                    0 -> feel(Mood.Happy, 1600, jump = true)
                    1 -> feel(Mood.Wink, 900)
                    2 -> {
                        // Curious: a slow look around, then back to the middle.
                        glance.animateTo(Offset(-.9f, -.3f), tween(380, easing = FastOutSlowInEasing))
                        delay(500)
                        glance.animateTo(Offset(.9f, -.3f), tween(520, easing = FastOutSlowInEasing))
                        delay(500)
                        glance.animateTo(Offset.Zero, spring(.6f, 200f))
                    }
                    else -> feel(Mood.Sleepy, 3200)
                }
            }
        }
        LaunchedEffect(typing) {
            glance.animateTo(if (typing) Offset(0f, 1f) else Offset.Zero, spring(.7f, 260f))
            if (typing) feel(Mood.Happy, 700)
        }
        val context = LocalContext.current
        LifecycleResumeEffect(context) {
            val sensors = context.getSystemService(SensorManager::class.java)
            val accelerometer = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            var primed = false
            val gravity = FloatArray(3)
            val rest = FloatArray(2)
            var lastShake = 0L
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val v = event.values
                    if (!primed) {
                        v.copyInto(gravity, 0, 0, 3); rest[0] = v[0]; rest[1] = v[1]; primed = true
                    }
                    for (i in 0..2) gravity[i] += (v[i] - gravity[i]) * .2f
                    // The resting pose drifts slowly to how the phone is held, so the eyes follow movement, then settle.
                    rest[0] += (gravity[0] - rest[0]) * .015f
                    rest[1] += (gravity[1] - rest[1]) * .015f
                    val dx = -(gravity[0] - rest[0]) / 3.5f
                    val dy = (gravity[1] - rest[1]) / 3.5f
                    scope.launch { look.animateTo(Offset(dx.coerceIn(-1f, 1f), dy.coerceIn(-1f, 1f)), spring(.5f, 180f)) }
                    scope.launch { tilt.animateTo((dx * 7f).coerceIn(-7f, 7f), spring(.4f, 120f)) }
                    val jolt = sqrt((0..2).sumOf { ((v[it] - gravity[it]) * (v[it] - gravity[it])).toDouble() })
                    if (jolt > 9 && event.timestamp - lastShake > 1_500_000_000L) {
                        lastShake = event.timestamp
                        feel(Mood.Surprised, 1200, jump = true)
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (accelerometer != null) sensors.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
            onPauseOrDispose { sensors?.unregisterListener(listener) }
        }
    }

    var taps by remember { mutableStateOf(0 to 0L) }
    Canvas(
        modifier.clearAndSetSemantics { }.pointerInput(reducedMotion) {
            detectTapGestures {
                val now = System.currentTimeMillis()
                val count = if (now - taps.second < 700) taps.first + 1 else 1
                taps = count to now
                if (count >= 3) feel(Mood.Love, 1800, jump = true) else feel(Mood.Happy, 1100, jump = true)
            }
        },
    ) {
        val w = size.width
        val h = size.height
        val body = Rect(w * .08f, h * .14f, w * .92f, h * .98f)
        val bw = body.width
        val pivot = Offset(body.center.x, body.bottom)
        val b = breath.value
        withTransform({
            translate(0f, hop.value * h)
            rotate(tilt.value, pivot)
            scale(appear.value * (1f - .015f * b) * (2f - squash.value), appear.value * (1f + .025f * b) * squash.value, pivot)
        }) {
            val dome = CornerRadius(bw / 2)
            val foot = CornerRadius(bw * .2f)
            drawPath(Path().apply { addRoundRect(RoundRect(body, dome, dome, foot, foot)) }, ink)
            val eyeW = bw * .11f
            val eyeH = bw * .19f
            val gaze = look.value + glance.value
            val eyeY = body.top + body.height * .42f + gaze.y.coerceIn(-1f, 1f) * body.height * .07f
            val spread = bw * .17f
            val shift = gaze.x.coerceIn(-1f, 1f) * bw * .08f
            for (side in listOf(-1, 1)) {
                val c = Offset(body.center.x + side * spread + shift, eyeY)
                when (mood) {
                    Mood.Neutral -> capsule(cut, c, eyeW, eyeH * blink.value)
                    Mood.Happy -> arc(cut, c, eyeW, up = true)
                    Mood.Wink -> if (side < 0) capsule(cut, c, eyeW, eyeH) else arc(cut, c, eyeW, up = true)
                    Mood.Sleepy -> arc(cut, c, eyeW * .9f, up = false)
                    Mood.Surprised -> drawCircle(cut, eyeW * .78f, c)
                    Mood.Love -> heart(cut, c, eyeW * 1.9f)
                }
            }
            val mouth = Offset(body.center.x + shift * .6f, eyeY + eyeH * .85f)
            when (mood) {
                Mood.Happy, Mood.Love, Mood.Wink -> drawArc(cut, 0f, 180f, false, mouth - Offset(bw * .07f, bw * .05f),
                    Size(bw * .14f, bw * .1f), style = Stroke(eyeW * .42f, cap = StrokeCap.Round))
                Mood.Surprised -> drawCircle(cut, bw * .04f, mouth)
                else -> Unit
            }
        }
        if (mood == Mood.Sleepy) {
            // A little "z" floating off the top corner.
            val z = Offset(body.right - bw * .02f, body.top + h * .02f - b * h * .05f)
            val s = bw * .1f
            drawPath(Path().apply {
                moveTo(z.x, z.y); lineTo(z.x + s, z.y); lineTo(z.x, z.y + s); lineTo(z.x + s, z.y + s)
            }, ink, style = Stroke(s * .22f, cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.capsule(color: Color, center: Offset, width: Float, height: Float) {
    val h = height.coerceAtLeast(width * .35f)
    drawRoundRect(color, Offset(center.x - width / 2, center.y - h / 2), Size(width, h), CornerRadius(width / 2))
}

/** Closed, smiling eye (an upturned arc) or a sleeping one (downturned). */
private fun DrawScope.arc(color: Color, center: Offset, width: Float, up: Boolean) {
    val d = width * 1.7f
    drawArc(color, if (up) 180f else 0f, 180f, false, Offset(center.x - d / 2, center.y - d / 2 + if (up) d * .25f else -d * .25f),
        Size(d, d), style = Stroke(width * .5f, cap = StrokeCap.Round))
}

private fun DrawScope.heart(color: Color, center: Offset, size: Float) {
    val s = size / 2
    drawPath(Path().apply {
        moveTo(center.x, center.y + s * .9f)
        cubicTo(center.x - s * 1.3f, center.y + s * .05f, center.x - s * .7f, center.y - s * 1.05f, center.x, center.y - s * .35f)
        cubicTo(center.x + s * .7f, center.y - s * 1.05f, center.x + s * 1.3f, center.y + s * .05f, center.x, center.y + s * .9f)
        close()
    }, color)
}
