package com.allniteco.nitelm.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import kotlinx.coroutines.withTimeoutOrNull

/** What the bot is doing; each has its own face. */
internal enum class BotActivity { Idle, Typing, LoadingModel, Processing, Generating }

// A ball with two eyes and nothing else. The ball never moves or changes size: every feeling comes from the eyes' shape
// and timing, and from where on the ball they sit, as if a head were turning. Each face is a set of numbers, all in
// degrees on the ball, so any can morph into any other: an open eye flattens into a closed one and back.
private class Eye(
    val x: Float, val y: Float = 0f, val w: Float = 17f, val h: Float = 38f,
    /** How far the middle is raised above the ends: + is a happy arch, - a sleepy one. */ val bend: Float = 0f,
)

private class Face(val left: Eye, val right: Eye, val yaw: Float = 0f, val pitch: Float = 0f, val roll: Float = 0f)

private fun lerp(a: Eye, b: Eye, t: Float) = Eye(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.w, b.w, t), lerp(a.h, b.h, t),
    lerp(a.bend, b.bend, t))

private fun lerp(a: Face, b: Face, t: Float) = Face(lerp(a.left, b.left, t), lerp(a.right, b.right, t),
    lerp(a.yaw, b.yaw, t), lerp(a.pitch, b.pitch, t), lerp(a.roll, b.roll, t))

/** How thick a closed eye is. */
private const val LID = 5.8f

private fun both(x: Float, w: Float, h: Float, yaw: Float = 0f, pitch: Float = 0f, roll: Float = 0f, y: Float = 0f, bend: Float = 0f) =
    Face(Eye(-x, y, w, h, bend), Eye(x, y, w, h, bend), yaw, pitch, roll)

/** At rest, "New moon": calm, open eyes, looking up a little. The opening animation ends on exactly this face (tools/brand/gen_brand.py). */
private val Neutral = both(20f, 17f, 38f, 20f, 14f, -10f)
/** Reading along while you type: eyes a little wider. */
private val Curious = both(20f, 18f, 42f, pitch = 8f)
/** Hello, and a model has just loaded. */
private val Happy = both(20f, 25f, LID, 8f, 12f, -6f, y = -4f, bend = 6f)
/** Shaken: small round eyes that roll in circles. */
private val Dizzy = both(20f, 14f, 14f, pitch = 8f)
private val Sleepy = both(20f, 24f, LID, 10f, -4f, -6f, bend = -5f)
/** Thinking: small round eyes that wander from side to side. */
private val Thinking = both(19f, 19f, 19f, pitch = 14f)
/** Writing an answer: eyes on the line. */
private val Reading = both(19f, 17f, 32f, pitch = -8f)

// Touch reactions.
/** One tap: a wink... */
private val Wink = Face(Eye(-20f, 0f, 17f, 37f), Eye(20f, -4f, 28f, LID, 5f), -12f, 12f, 9f)
/** ...and the next, a glance to one side or the other. */
private val SideGlances = listOf(both(16f, 14.5f, 34f, 34f, 20f, -8f), both(16f, 14.5f, 34f, -34f, 20f, 8f))
/** Two taps: fond, softly closed eyes. */
private val Fond = both(19f, 24f, LID, -8f, 8f, 7f, y = -3f, bend = 5f)
/** Many quick taps: surprised. */
private val Surprised = both(20f, 24f, 42f, pitch = 12f)
/** Held: eyes close into gentle curves, like being petted. */
private val Cozy = both(20f, 25f, LID, pitch = 2f, bend = -5f)

/**
 * Where the head turns, in degrees, for a face that rests at [yaw], [pitch] while the eyes look towards [gaze] (-1..1, y down).
 * The further it looks, the less the resting pose counts, so it reaches every side alike and comes back to that pose.
 */
internal fun headTurn(yaw: Float, pitch: Float, gaze: Offset): Offset {
    val rest = 1f - min(1f, gaze.getDistance())
    return Offset(yaw * rest + gaze.x * 30f, pitch * rest - gaze.y * 20f)
}

/** Towards a letter being typed at [letter], for eyes at [eyes] in the middle of the screen: its edges are as far as they turn. */
internal fun gazeAt(letter: Offset, eyes: Offset, reach: Float): Offset {
    val down = letter.y - eyes.y
    return Offset(((letter.x - eyes.x) / max(eyes.x, 1f)).coerceIn(-1f, 1f), down / (abs(down) + reach))
}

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
 * The NiteLM bot, a small moon: dark on a light screen, light on a dark one. Only its eyes move: the body stays still
 * and exactly as large as [modifier] makes it, whatever it is doing. On the home screen the eyes blink and glance around like a person's, follow your finger and the phone's tilt,
 * follow the letters while you type, circle while a model loads, close when left alone and open when you return, and
 * react to touches and shakes. In a chat they wander while it thinks and read along while the answer is written.
 * [finger] is a touch point and [caret] the typing cursor, in root coordinates, or null.
 */
@Composable
internal fun PeekBot(
    modifier: Modifier,
    doing: BotActivity,
    reducedMotion: Boolean,
    interactive: Boolean = true,
    caret: () -> Offset? = { null },
    finger: () -> Offset? = { null },
) {
    val dark = LocalDarkAppearance.current
    // Switching themes turns the moon smoothly rather than in a cut.
    val night by animateFloatAsState(if (dark) 1f else 0f, tween(450), label = "bot phase")
    val motion = !reducedMotion
    val alive = motion && interactive
    val morph = remember { FaceMorph(Neutral) }
    val look = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val follow = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val saccade = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val focus = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val blink = remember { Animatable(1f) }
    val dizzy = remember { Animatable(0f) }
    val presses = remember { mutableListOf<Long>() }
    val glance = remember { booleanArrayOf(false) }
    val eyePath = remember { Path() }
    val haptics = LocalHapticFeedback.current
    val appear = remember { Animatable(if (motion) 0f else 1f) }
    val transition = rememberInfiniteTransition(label = "bot")
    // One looping clock for rhythms; every rhythm uses whole cycles per loop so the wrap is seamless.
    val clock = if (motion) transition.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "clock")
    else remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    // Cold start: the opening animation's bot becomes this one (see LaunchHandoff).
    val handoff = if (interactive && motion) LocalLaunchHandoff.current else null
    val arriving = remember { handoff?.awaiting == true }
    // What the app is doing shows once Home is there; the opening has a face of its own.
    val opening by remember { derivedStateOf { arriving && handoff!!.settle < 1f } }
    val activity = if (opening) BotActivity.Idle else doing
    val activityNow by rememberUpdatedState(activity)
    var reaction by remember { mutableStateOf<Face?>(null) }
    var reactionJob by remember { mutableStateOf<Job?>(null) }
    var asleep by remember { mutableStateOf(false) }
    val lastActive = remember { longArrayOf(System.currentTimeMillis()) }
    var center by remember { mutableStateOf(Offset.Zero) }
    val arrive = remember { Animatable(if (arriving) 0f else 1f) }
    var from by remember { mutableStateOf(Offset.Zero) }
    var body by remember { mutableStateOf<Offset?>(null) }
    val reach = with(LocalDensity.current) { 60.dp.toPx() }
    val titleDrop = with(LocalDensity.current) { 92.dp.toPx() }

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
        activity == BotActivity.Generating -> Reading
        // Under the opening screen it still wears that screen's face, so the change of hands cannot be seen.
        arriving && handoff?.awaiting == true -> Neutral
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
            try {
                handoff.title = arrival.center + Offset(0f, titleDrop)
                val reading = launch { snapshotFlow { handoff.typed }.collect { launch { follow.animateTo(Offset(it * 1.3f - .95f, .75f), spring(1f, 900f)) } } }
                snapshotFlow { handoff.leaving || handoff.title == null }.first { it }
                reading.cancel()
                // It smiles while the title falls apart, and keeps smiling all the way home.
                launch { follow.animateTo(Offset.Zero, spring(.8f, 600f)) }
                launch { react(Happy, 1500) }
                snapshotFlow { handoff.title }.first { it == null }
                arrive.animateTo(1f, spring(.85f, 600f)) { handoff.settle = value }
            } finally {
                // Whatever interrupts it, Home must never stay hidden.
                handoff.title = null
                handoff.settle = 1f
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2200, 5600))
                if (morph.to.left.h <= LID) continue
                blinkOnce()
                if (Random.nextInt(5) == 0) { delay(90); blinkOnce() }
            }
        }
    }
    if (alive) {
        val free = activity == BotActivity.Idle && !asleep && !opening && reaction == null
        LaunchedEffect(free) {
            // People glance around in small, quick jumps rather than drifting: a look or two anywhere, then back to rest.
            val touched = suspend { snapshotFlow { finger() }.first { it != null } }
            while (true) {
                saccade.animateTo(Offset.Zero, spring(1f, 900f))
                if (!free) break
                delay(Random.nextLong(1200, 3000))
                for (look in 0..Random.nextInt(3)) {
                    if (finger() != null) break
                    val way = Random.nextFloat() * 2 * PI.toFloat()
                    val far = .5f + .4f * Random.nextFloat()
                    saccade.animateTo(Offset(cos(way), sin(way) * .8f) * far, spring(1f, 1400f))
                    if (Random.nextInt(4) == 0) blinkOnce()
                    // A finger on the screen takes its attention at once.
                    withTimeoutOrNull(Random.nextLong(500, 1300)) { touched() }
                }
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
                if (activityNow == BotActivity.Idle && !asleep && reaction == null && finger() == null) react(if (Random.nextBoolean()) Wink else SideGlances.random(), 1300)
            }
        }
        var wasLoading by remember { mutableStateOf(false) }
        LaunchedEffect(activity) {
            if (wasLoading && activity == BotActivity.Idle) react(Happy, 1700)
            wasLoading = activity == BotActivity.LoadingModel
            if (activity != BotActivity.Idle) wake()
            // Each letter moves the eyes along the line; a new line takes them back to its start.
            if (activity == BotActivity.Typing) snapshotFlow { caret()?.let { gazeAt(it, center, reach) } ?: Offset(0f, .75f) }
                .collectLatest { focus.animateTo(it, spring(.9f, 500f)) }
            focus.animateTo(Offset.Zero, spring(.75f, 240f))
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
                    // Typing shakes the phone a little; the eyes stay on the letters.
                    val tilt = if (activityNow == BotActivity.Typing) Offset.Zero else Offset(dx.coerceIn(-1f, 1f), dy.coerceIn(-1f, 1f))
                    scope.launch { look.animateTo(tilt, spring(.5f, 180f)) }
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
                    onTap = {
                        if (reaction !== Surprised) { react(if (glance[0]) SideGlances.random() else Wink, 1300); glance[0] = !glance[0] }
                    },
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
        // Where the head turns by itself while it is busy, in degrees; whole turns per loop.
        val turn = (2 * PI * c).toFloat()
        val busy = if (!motion) Offset.Zero else when (activity) {
            BotActivity.LoadingModel -> Offset(cos(turn * 2) * 18f, sin(turn * 2) * 13f)
            BotActivity.Processing -> Offset(sin(turn * 2) * 28f, 0f)
            BotActivity.Generating -> Offset(sin(turn * 3) * 22f, 0f)
            else -> Offset.Zero
        }
        val spin = dizzy.value
        // Shaken, the eyes roll in small opposite circles that slow to a stop.
        val roll = { k: Int ->
            if (reaction !== Dizzy) Offset.Zero
            else (spin * 6 * PI + k * PI).let { Offset(cos(it).toFloat(), sin(it).toFloat()) * 6f * (1f - spin) }
        }
        translate((size.width - 180f * unit) / 2, (size.height - 160f * unit) / 2) {
            scale(unit, Offset.Zero) {
                drawCircle(Brush.radialGradient(
                    *Array(Shade.size) { Shade[it] to lerp(Dark[it], Light[it], night) },
                    center = Center + Offset(.3f, -.42f) * BALL, radius = 1.5f * BALL,
                ), BALL, Center)
                val color = lerp(Paper, Ink, night)
                // Far enough round to be a glance, never so far that an eye leaves the ball.
                val head = headTurn(f.yaw, f.pitch, g)
                val yaw = (head.x + busy.x).coerceIn(-42f, 42f)
                val pitch = (head.y - busy.y).coerceIn(-32f, 32f)
                eye(eyePath, f.left, color, blink.value, yaw, pitch, f.roll, roll(0))
                eye(eyePath, f.right, color, blink.value, yaw, pitch, f.roll, roll(1))
            }
        }
    }
}

/** The ball, in the bot's 180 x 160 units. */
private const val BALL = 60f
private val Center = Offset(90f, 82.25f)

// Matte: one soft light from above and no shine. The same stops as the app icon and the opening.
private val Shade = floatArrayOf(0f, .35f, .65f, 1f)
private val Light = listOf(Color(0xFFFCFCFB), Color(0xFFF3F3F2), Color(0xFFD9D9D8), Color(0xFFA6A6A5))
private val Dark = listOf(Color(0xFF4A4A4B), Color(0xFF38383A), Color(0xFF242425), Color(0xFF141415))
private val Ink = Color(0xFF191919)
private val Paper = Color(0xFFF7F7F6)

private const val ARC = 6
private const val SIDE = 3
private const val POINTS = 4 * (ARC + SIDE)

/**
 * An eye laid on the ball and seen from the front, with the head turned by [yaw], [pitch] and [roll] degrees. Its outline
 * always has the same points, so a [blink] (1 open, 0 shut) or another face is only other numbers.
 */
private fun DrawScope.eye(path: Path, e: Eye, color: Color, blink: Float, yaw: Float, pitch: Float, roll: Float, shift: Offset) {
    val h = max(min(LID, e.h), e.h * blink)
    val bend = e.bend - 3f * (1f - blink) * if (e.h > LID) 1f else 0f
    val r = min(e.w, h) / 2
    val ax = e.w / 2 - r
    val ay = h / 2 - r
    val rad = (PI / 180).toFloat()
    val cy = cos(yaw * rad); val sy = sin(yaw * rad)
    val cp = cos(pitch * rad); val sp = sin(pitch * rad)
    val cr = cos(roll * rad); val sr = sin(roll * rad)
    val ex = (e.x + shift.x) * rad
    val ey = (e.y + shift.y) * rad
    val xs = FloatArray(POINTS)
    val ys = FloatArray(POINTS)
    var n = 0
    fun add(px: Float, flat: Float) {
        // Bent along the arch, square to it, so a closed eye is as thick at its ends as in the middle.
        val across = px / (e.w / 2)
        val slope = -4f * bend * across / e.w
        val len = sqrt(1f + slope * slope)
        val py = bend * (1f - across * across) + flat / len
        // Bent onto the ball from the eye's own middle, so it keeps its shape wherever it sits.
        val u = (px - flat * slope / len) * rad; val v = py * rad
        val away = sqrt(u * u + v * v)
        val k = if (away < 1e-4f) 1f else sin(away) / away
        val c = cos(away)
        val x0 = c * cos(ey) * sin(ex) + k * u * cos(ex) - k * v * sin(ey) * sin(ex)
        val y0 = c * sin(ey) + k * v * cos(ey)
        val z0 = c * cos(ey) * cos(ex) - k * u * sin(ex) - k * v * sin(ey) * cos(ex)
        val x1 = cr * x0 + sr * y0
        val y1 = -sr * x0 + cr * y0
        val y2 = cp * y1 + sp * z0
        val z2 = -sp * y1 + cp * z0
        xs[n] = Center.x + BALL * (cy * x1 + sy * z2)
        ys[n++] = Center.y - BALL * y2
    }
    for (q in 0..3) {
        val sx = if (q == 0 || q == 3) 1f else -1f
        val sy2 = if (q < 2) 1f else -1f
        for (i in 0 until ARC) {
            val a = ((q + i / (ARC - 1f)) * PI / 2).toFloat()
            add(sx * ax + r * cos(a), sy2 * ay + r * sin(a))
        }
        for (i in 1..SIDE) {
            val t = 1f - 2f * i / (SIDE + 1)
            if (q % 2 == 0) add(sx * ax * t, sy2 * (ay + r)) else add(sx * (ax + r), sy2 * ay * t)
        }
    }
    // A closed Catmull-Rom curve through the points: no corner shows at any size.
    path.rewind()
    path.moveTo(xs[0], ys[0])
    for (i in 0 until POINTS) {
        val a = (i + POINTS - 1) % POINTS; val c = (i + 1) % POINTS; val d = (i + 2) % POINTS
        path.cubicTo(xs[i] + (xs[c] - xs[a]) / 6, ys[i] + (ys[c] - ys[a]) / 6, xs[c] - (xs[d] - xs[i]) / 6, ys[c] - (ys[d] - ys[i]) / 6, xs[c], ys[c])
    }
    path.close()
    drawPath(path, color)
}
