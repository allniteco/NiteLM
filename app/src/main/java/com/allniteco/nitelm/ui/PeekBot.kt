package com.allniteco.nitelm.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the bot is doing; each has its own face. */
internal enum class BotActivity { Idle, Typing, LoadingModel, Processing, Generating }

// Two eyes and nothing else: the body never moves or changes size, so every feeling comes from the eyes' shape and
// timing. Each face is a set of numbers in the 180 x 160 units of the expression sheet, so any can morph into any
// other continuously: an open eye squashes into a closed arc and back.
private class Eye(
    val x: Float, val y: Float, val w: Float = 11f, val h: Float = 20f,
    /** 1 = open capsule, 0 = closed arc. */ val open: Float = 1f,
    /** Closed-arc bend: + is a happy ∩, - a sleepy ∪. */ val curve: Float = -1.5f,
    /** How much of the eye the raised lower lid covers, as when smiling. */ val cheek: Float = 0f,
)

private class Face(val left: Eye, val right: Eye)

private fun lerp(a: Eye, b: Eye, t: Float) = Eye(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.w, b.w, t), lerp(a.h, b.h, t),
    lerp(a.open, b.open, t), lerp(a.curve, b.curve, t), lerp(a.cheek, b.cheek, t))

private fun lerp(a: Face, b: Face, t: Float) = Face(lerp(a.left, b.left, t), lerp(a.right, b.right, t))

/** The one line weight of every closed eye. */
private const val LINE = 4.4f

/** The opening animation ends on exactly this face, so the bot starts from it. */
private val Plain = Face(Eye(70f, 79.5f, 10f, 19f), Eye(110f, 79.5f, 10f, 19f))
/** At rest: calm, open eyes. */
private val Neutral = Face(Eye(70f, 77.5f), Eye(110f, 77.5f))
/** Reading along while you type: eyes a little wider. */
private val Curious = Face(Eye(70f, 77f, 11.5f, 22f), Eye(110f, 76f, 12f, 24f))
private val Happy = Face(Eye(70f, 78f, 13f, 20f, 0f, 6.5f), Eye(110f, 78f, 13f, 20f, 0f, 6.5f))
/** A model has just loaded: wide eyes that smile. */
private val Delighted = Face(Eye(70f, 77f, 14f, 23f, cheek = .34f), Eye(110f, 77f, 14f, 23f, cheek = .34f))
/** Shaken: small round eyes that roll in circles. */
private val Dizzy = Face(Eye(70f, 79f, 9f, 9f), Eye(110f, 79f, 9f, 9f))
private val Sleepy = Face(Eye(70f, 83f, 11f, 19f, 0f, -2.6f), Eye(110f, 83f, 11f, 19f, 0f, -2.6f))
/** Thinking: small round eyes that wander from side to side. */
private val Thinking = Face(Eye(70f, 76f, 12f, 12f), Eye(110f, 76f, 12f, 12f))

// Touch reactions.
/** One tap: a wink. */
private val Wink = Face(Eye(70f, 79f, 12f, 20f, 0f, 4.6f), Eye(110f, 76.5f, 12f, 22f, cheek = .16f))
/** Two taps: fond, softly closed eyes. */
private val Fond = Face(Eye(71f, 79f, 11.5f, 20f, 0f, 5f), Eye(109f, 79f, 11.5f, 20f, 0f, 5f))
/** Many quick taps: surprised. */
private val Surprised = Face(Eye(70f, 76f, 17f, 25f), Eye(110f, 76f, 17f, 25f))
/** Held: eyes close into gentle curves, like being petted. */
private val Cozy = Face(Eye(70f, 81f, 12f, 19f, 0f, -2.6f), Eye(110f, 81f, 12f, 19f, 0f, -2.6f))

private class FaceMorph(start: Face) {
    var from by mutableStateOf(start)
    var to by mutableStateOf(start)
    val progress = Animatable(1f)
    fun current() = lerp(from, to, progress.value)
    suspend fun go(target: Face, spec: AnimationSpec<Float>) {
        from = current()
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, spec)
    }
    suspend fun snap(target: Face) {
        from = target
        to = target
        progress.snapTo(1f)
    }
}

/**
 * The NiteLM bot. Only its eyes move: the body stays still and exactly as large as [modifier] makes it, whatever it is
 * doing. On the home screen the eyes blink and glance around like a person's, follow your finger and the phone's tilt,
 * look at the composer while you type, circle while a model loads, close when left alone and open when you return, and
 * react to touches and shakes. In a chat they wander while it thinks and read along while the answer is written.
 * [finger] is a touch point in root coordinates, or null.
 */
@Composable
internal fun PeekBot(
    modifier: Modifier,
    activity: BotActivity,
    reducedMotion: Boolean,
    interactive: Boolean = true,
    finger: () -> Offset? = { null },
) {
    val dark = LocalDarkAppearance.current
    // Switching themes inverts the bot smoothly rather than in a cut.
    val ink by animateColorAsState(if (dark) Color.White else Color.Black, tween(450), label = "bot body")
    val cut by animateColorAsState(MaterialTheme.colorScheme.background, tween(450), label = "bot features")
    val motion = !reducedMotion
    val alive = motion && interactive
    val morph = remember { FaceMorph(Plain) }
    val look = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val follow = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val saccade = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val focus = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val blink = remember { Animatable(1f) }
    val dizzy = remember { Animatable(0f) }
    val presses = remember { mutableListOf<Long>() }
    val haptics = LocalHapticFeedback.current
    val appear = remember { Animatable(if (motion) 0f else 1f) }
    val transition = rememberInfiniteTransition(label = "bot")
    // One looping clock for rhythms; every rhythm uses whole cycles per loop so the wrap is seamless.
    val clock = if (motion) transition.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "clock")
    else remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val activityNow by rememberUpdatedState(activity)
    var reaction by remember { mutableStateOf<Face?>(null) }
    var reactionJob by remember { mutableStateOf<Job?>(null) }
    var asleep by remember { mutableStateOf(false) }
    val lastActive = remember { longArrayOf(System.currentTimeMillis()) }
    var center by remember { mutableStateOf(Offset.Zero) }
    // Cold start: the opening animation's bot becomes this one (see LaunchHandoff).
    val handoff = if (interactive && motion) LocalLaunchHandoff.current else null
    val arriving = remember { handoff?.awaiting == true }
    val arrive = remember { Animatable(if (arriving) 0f else 1f) }
    var from by remember { mutableStateOf(Offset.Zero) }
    var body by remember { mutableStateOf<Offset?>(null) }
    val reach = with(LocalDensity.current) { 60.dp.toPx() }

    suspend fun blinkOnce(slow: Boolean = false) {
        blink.animateTo(0f, tween(if (slow) 140 else 75, easing = FastOutLinearInEasing))
        blink.animateTo(1f, tween(if (slow) 260 else 150, easing = LinearOutSlowInEasing))
    }
    fun react(face: Face, hold: Long, dizzyFit: Boolean = false) {
        if (!alive) return
        reactionJob?.cancel()
        reactionJob = scope.launch {
            reaction = face
            if (Random.nextBoolean()) launch { blinkOnce() }
            if (dizzyFit) {
                dizzy.snapTo(0f)
                dizzy.animateTo(1f, tween(hold.toInt(), easing = LinearEasing))
            } else delay(hold)
            reaction = null
        }
    }
    fun wake() {
        lastActive[0] = System.currentTimeMillis()
        if (!asleep) return
        asleep = false
        scope.launch {
            delay(350)
            blinkOnce(slow = true)
            delay(120)
            blinkOnce()
        }
    }

    val face = reaction ?: when {
        activity == BotActivity.Processing -> Thinking
        // Under the opening screen it still wears that screen's face, so the change of hands cannot be seen.
        arriving && handoff?.awaiting == true -> Plain
        asleep -> Sleepy
        activity == BotActivity.Typing && interactive -> Curious
        else -> Neutral
    }
    LaunchedEffect(face, motion) {
        if (!motion) morph.snap(face)
        else morph.go(face, when {
            face === Sleepy -> tween(2600, easing = FastOutSlowInEasing) // eyelids grow heavy, slowly
            morph.to === Sleepy -> tween(800, easing = FastOutSlowInEasing) // waking up
            else -> spring(.78f, 340f)
        })
    }

    if (motion) {
        LaunchedEffect(Unit) {
            if (arriving) { appear.snapTo(1f); return@LaunchedEffect }
            appear.animateTo(1f, tween(300))
            if (interactive) react(Happy, 1400)
        }
        // Runs once: keyed on the layout it restarted on every relayout while Home settled, and never let go of the splash.
        if (arriving && handoff != null) LaunchedEffect(Unit) {
            val arrival = snapshotFlow { handoff.arrival }.filterNotNull().first()
            val mine = snapshotFlow { body }.filterNotNull().first()
            // Draw exactly over the opening bot for one frame, let the opening screen go, then glide home.
            from = arrival.center - mine
            arrive.snapTo(0f)
            withFrameNanos { }
            withFrameNanos { }
            arrival.shown()
            handoff.awaiting = false
            handoff.arrival = null
            launch { delay(380); react(Happy, 1400) }
            arrive.animateTo(1f, spring(.8f, 160f)) { handoff.settle = value }
            handoff.settle = 1f
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2200, 5600))
                if (morph.to.left.open < .9f) continue
                blinkOnce()
                if (Random.nextInt(5) == 0) { delay(90); blinkOnce() }
            }
        }
    }
    if (alive) {
        LaunchedEffect(Unit) {
            // People glance around in small, quick jumps rather than drifting.
            while (true) {
                delay(Random.nextLong(900, 2800))
                if (activityNow != BotActivity.Idle || asleep || finger() != null) {
                    saccade.animateTo(Offset.Zero, spring(1f, 900f)); continue
                }
                val target = if (Random.nextInt(3) == 0) Offset.Zero
                else Offset(Random.nextFloat() * .7f - .35f, Random.nextFloat() * .45f - .25f)
                saccade.animateTo(target, spring(1f, 1400f))
                if (Random.nextInt(4) == 0) blinkOnce()
            }
        }
        LaunchedEffect(Unit) {
            snapshotFlow { finger() }.collect { touch ->
                val target = touch?.let {
                    wake()
                    val d = it - center
                    d / (d.getDistance() + reach)
                } ?: Offset.Zero
                launch { follow.animateTo(target, spring(.6f, 320f)) }
            }
        }
        LaunchedEffect(Unit) {
            // Now and then a small expression of its own.
            while (true) {
                delay(Random.nextLong(9_000, 17_000))
                if (activityNow == BotActivity.Idle && !asleep && reaction == null && finger() == null) react(if (Random.nextInt(3) == 0) Wink else Curious, 1300)
            }
        }
        var wasLoading by remember { mutableStateOf(false) }
        LaunchedEffect(activity) {
            if (wasLoading && activity == BotActivity.Idle) react(Delighted, 1700)
            wasLoading = activity == BotActivity.LoadingModel
            if (activity != BotActivity.Idle) wake()
            focus.animateTo(if (activity == BotActivity.Typing) Offset(0f, 1f) else Offset.Zero, spring(.75f, 240f))
            // Left alone, it slowly closes its eyes.
            while (activity == BotActivity.Idle) {
                delay(1000)
                if (!asleep && reaction == null && System.currentTimeMillis() - lastActive[0] > 25_000) asleep = true
            }
        }
        val context = LocalContext.current
        val resumed = remember { booleanArrayOf(false) }
        LifecycleResumeEffect(context) {
            // Back in the app: it was dozing, and wakes up.
            if (resumed[0]) { asleep = true; scope.launch { morph.snap(Sleepy); delay(200); wake() } }
            resumed[0] = true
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
                    // The resting pose drifts to how the phone is held, so the eyes follow gravity as it moves, then settle.
                    rest[0] += (gravity[0] - rest[0]) * .015f
                    rest[1] += (gravity[1] - rest[1]) * .015f
                    val dx = -(gravity[0] - rest[0]) / 3.5f
                    val dy = (gravity[1] - rest[1]) / 3.5f
                    if (abs(dx) > .2f || abs(dy) > .2f) wake()
                    scope.launch { look.animateTo(Offset(dx.coerceIn(-1f, 1f), dy.coerceIn(-1f, 1f)), spring(.5f, 180f)) }
                    val jolt = sqrt((0..2).sumOf { ((v[it] - gravity[it]) * (v[it] - gravity[it])).toDouble() })
                    if (jolt > 9 && event.timestamp - lastShake > 2_500_000_000L) {
                        lastShake = event.timestamp
                        wake()
                        react(Dizzy, 2400, dizzyFit = true)
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (accelerometer != null) sensors.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
            onPauseOrDispose { sensors?.unregisterListener(listener) }
        }
    }

    Canvas(
        modifier.clearAndSetSemantics { }
            .graphicsLayer {
                // Hidden under the opening screen until it hands over; then it starts where the opening bot ended.
                alpha = if (arriving && handoff?.awaiting == true && handoff.arrival == null) 0f else appear.value
                translationX = from.x * (1f - arrive.value)
                translationY = from.y * (1f - arrive.value)
            }
            .onGloballyPositioned {
                center = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                val u = min(it.size.width / 180f, it.size.height / 160f)
                // The body's bounding-box centre in window pixels: what the opening animation lines up with.
                body = it.positionInWindow() + Offset(it.size.width / 2f, (it.size.height - 160f * u) / 2 + 82.25f * u)
            }
            .then(if (!alive) Modifier else Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        wake()
                        val now = System.currentTimeMillis()
                        presses.removeAll { now - it > 900 }
                        presses += now
                        // A third press within the window turns into the many-taps reaction, and each more extends it.
                        if (presses.size >= 3) react(Surprised, 900)
                        tryAwaitRelease()
                        if (reaction === Cozy) react(Cozy, 450)
                    },
                    onTap = { if (reaction !== Surprised) react(Wink, 1300) },
                    onDoubleTap = { if (reaction !== Surprised) react(Fond, 1800) },
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        react(Cozy, 60_000)
                    },
                )
            }),
    ) {
        val unit = min(size.width / 180f, size.height / 160f)
        val f = morph.current()
        val c = clock.value
        val g = (look.value + follow.value + saccade.value + focus.value).let { Offset(it.x.coerceIn(-1f, 1f), it.y.coerceIn(-1f, 1f)) }
        // Where the eyes wander by themselves while it is busy; whole turns per loop.
        val turn = (2 * PI * c).toFloat()
        val busy = if (!motion) Offset.Zero else when (activity) {
            BotActivity.LoadingModel -> Offset(cos(turn * 2) * 6f, sin(turn * 2) * 5f)
            BotActivity.Processing -> Offset(sin(turn * 2) * 11f, -4f)
            BotActivity.Generating -> Offset(sin(turn * 3) * 9f, 4f)
            else -> Offset.Zero
        }
        val spin = dizzy.value
        // Shaken, the eyes roll in small opposite circles that slow to a stop.
        val roll = { k: Int ->
            if (reaction !== Dizzy) Offset.Zero
            else (spin * 6 * PI + k * PI).let { Offset(cos(it).toFloat(), sin(it).toFloat()) * 3f * (1f - spin) }
        }
        translate((size.width - 180f * unit) / 2, (size.height - 160f * unit) / 2) {
            scale(unit, Offset.Zero) {
                drawPath(Body, ink)
                val shift = Offset(g.x * 9f, g.y * 6f + (1f - blink.value) * 1.2f) + busy
                eye(f.left, cut, ink, blink.value, shift + roll(0))
                eye(f.right, cut, ink, blink.value, shift + roll(1))
            }
        }
    }
}

/** The bot's silhouette from the expression sheet. */
private val Body = Path().apply {
    moveTo(42f, 110f); lineTo(42f, 78f)
    cubicTo(42f, 20f, 138f, 20f, 138f, 78f)
    lineTo(138f, 110f); quadraticTo(138f, 130f, 118f, 130f)
    lineTo(62f, 130f); quadraticTo(42f, 130f, 42f, 110f); close()
}

/** An eye that can be an open capsule or a closed arc, blending between them. */
private fun DrawScope.eye(e: Eye, color: Color, ink: Color, blink: Float, shift: Offset) {
    val x = e.x + shift.x
    val y = e.y + shift.y
    val open = e.open * blink
    val shown = ((open - .12f) / .25f).coerceIn(0f, 1f)
    if (shown > 0f) {
        val h = max(e.w * .45f, e.h * open)
        drawRoundRect(color.copy(alpha = color.alpha * shown), Offset(x - e.w / 2, y - h / 2), Size(e.w, h), CornerRadius(e.w / 2))
        // The lower lid is the face itself, rising over the eye.
        if (e.cheek > .01f) drawCircle(ink, e.w * .95f, Offset(x, y + h / 2 + e.w * .95f - h * e.cheek))
    }
    val closed = 1f - shown
    if (closed > 0f) {
        val half = e.w * .72f
        // A blink closes onto a gentle downward lid; a smile or sleep uses the face's own bend.
        val bend = if (e.open > .5f) -1.5f else e.curve
        drawPath(Path().apply {
            moveTo(x - half, y); quadraticTo(x, y - 2 * bend, x + half, y)
        }, color.copy(alpha = color.alpha * closed), style = Stroke(LINE, cap = StrokeCap.Round))
    }
}
