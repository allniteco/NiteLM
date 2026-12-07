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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.TransformOrigin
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

/** What the bot is doing; each has its own face, from the Orb Nite expression sheet. */
internal enum class BotActivity { Idle, Typing, LoadingModel, Processing, Generating }

// Every feature is a set of numbers in the 180 x 160 units of the expression sheet, so any face can morph into
// any other continuously: an open eye squashes into a closed arc, a mouth grows from its centre, eyes become dots.
private class Eye(
    val x: Float, val y: Float, val w: Float, val h: Float,
    /** 1 = open capsule, 0 = closed arc. */ val open: Float = 1f,
    /** Closed-arc bend: + is a happy ∩, - a sleepy ∪. */ val curve: Float = -1.5f,
    /** 1 = an x. */ val cross: Float = 0f,
    val stroke: Float = 5f,
    /** 1 = a heart. */ val heart: Float = 0f,
    /** 1 = a four-point star. */ val star: Float = 0f,
)

private class Face(
    val left: Eye, val right: Eye,
    val mouthY: Float = 97f, val mouthW: Float = 0f, val smile: Float = 0f, val mouthStroke: Float = 5f,
    val mouthO: Float = 0f, val barW: Float = 0f, val barH: Float = 0f,
    val dots: Float = 0f, val sink: Float = 0f, val tilt: Float = 0f, val stretch: Float = 0f,
    /** Soft rosy cheeks. */ val blush: Float = 0f,
)

private fun lerp(a: Eye, b: Eye, t: Float) = Eye(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.w, b.w, t), lerp(a.h, b.h, t),
    lerp(a.open, b.open, t), lerp(a.curve, b.curve, t), lerp(a.cross, b.cross, t), lerp(a.stroke, b.stroke, t),
    lerp(a.heart, b.heart, t), lerp(a.star, b.star, t))

private fun lerp(a: Face, b: Face, t: Float) = Face(lerp(a.left, b.left, t), lerp(a.right, b.right, t),
    lerp(a.mouthY, b.mouthY, t), lerp(a.mouthW, b.mouthW, t), lerp(a.smile, b.smile, t), lerp(a.mouthStroke, b.mouthStroke, t),
    lerp(a.mouthO, b.mouthO, t), lerp(a.barW, b.barW, t), lerp(a.barH, b.barH, t),
    lerp(a.dots, b.dots, t), lerp(a.sink, b.sink, t), lerp(a.tilt, b.tilt, t), lerp(a.stretch, b.stretch, t),
    lerp(a.blush, b.blush, t))

private val Neutral = Face(Eye(70f, 79.5f, 10f, 19f), Eye(110f, 79.5f, 10f, 19f))
private val Happy = Face(Eye(70f, 78f, 10f, 19f, 0f, 8.5f, stroke = 6f), Eye(110f, 78f, 10f, 19f, 0f, 8.5f, stroke = 6f),
    mouthY = 91f, mouthW = 14f, smile = 5.5f, mouthStroke = 6f)
private val Talk = Face(Eye(70f, 75.5f, 10f, 19f), Eye(110f, 75.5f, 10f, 19f), mouthY = 97f, barW = 20f, barH = 8f)
private val Dizzy = Face(Eye(70f, 78f, 10f, 12f, cross = 1f), Eye(110f, 78f, 10f, 12f, cross = 1f),
    mouthY = 99f, mouthW = 12f, smile = -3.5f, mouthStroke = 4f)
private val Sleepy = Face(Eye(70f, 82f, 9f, 19f, 0f, -3f), Eye(110f, 82f, 9f, 19f, 0f, -3f), sink = 8f)
private val Thinking = Face(Eye(66f, 80f, 10f, 10f), Eye(114f, 80f, 10f, 10f), dots = 1f, stretch = 1f)

// Tap reactions, one after another so every tap feels new.
/** Beaming: happy arcs, rosy cheeks and a wide smile. */
private val Delighted = Face(Eye(70f, 78f, 10f, 19f, 0f, 9f, stroke = 6f), Eye(110f, 78f, 10f, 19f, 0f, 9f, stroke = 6f),
    mouthY = 92f, mouthW = 16f, smile = 6f, mouthStroke = 6f, blush = 1f)
/** Heart eyes and a small smile. */
private val Adoring = Face(Eye(70f, 79f, 22f, 22f, heart = 1f), Eye(110f, 79f, 22f, 22f, heart = 1f),
    mouthY = 96f, mouthW = 10f, smile = 3f, blush = .7f)
/** Starry eyes, wonder-struck, mouth a little "o". */
private val Starstruck = Face(Eye(70f, 78f, 18f, 18f, star = 1f), Eye(110f, 78f, 18f, 18f, star = 1f),
    mouthY = 97f, mouthO = 4.5f, stretch = .4f)
/** Bashful: looks down and aside, cheeks pink, tiny smile. */
private val Shy = Face(Eye(68f, 84f, 9f, 13f), Eye(106f, 84f, 9f, 13f), mouthY = 98f, mouthW = 8f, smile = 2f,
    blush = 1f, tilt = 6f, sink = 2f)
/** Giggling: eyes squeezed into happy arcs, the body shakes with laughter. */
private val Giggle = Face(Eye(70f, 80f, 10f, 19f, 0f, 6f, stroke = 6f), Eye(110f, 80f, 10f, 19f, 0f, 6f, stroke = 6f),
    mouthY = 95f, mouthO = 5.5f, blush = .5f)
private val TapReactions = listOf(Delighted, Adoring, Starstruck, Shy, Giggle)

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
 * The NiteLM bot. On the home screen it is alive: it emerges and smiles, breathes, blinks and glances around like a
 * person, follows your finger and the phone's tilt, looks at the composer while you type, swells gently while a model
 * loads, dozes off when left alone and wakes when you return, and reacts to touches and shakes. In a chat it is a
 * small avatar that thinks with three dots and talks while the answer is written. [finger] is a touch point in root
 * coordinates, or null.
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
    val morph = remember { FaceMorph(Neutral) }
    val look = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val follow = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val saccade = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val focus = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val lean = remember { Animatable(0f) }
    val blink = remember { Animatable(1f) }
    val squash = remember { Animatable(1f) }
    val hop = remember { Animatable(0f) }
    val dizzy = remember { Animatable(0f) }
    val giggle = remember { Animatable(0f) }
    // How far into its doze the bot is: asleep, it floats gently where it is.
    val doze = remember { Animatable(0f) }
    var taps by remember { mutableIntStateOf(0) }
    val appear = remember { Animatable(if (motion) 0f else 1f) }
    val transition = rememberInfiniteTransition(label = "bot")
    val breath = if (motion) transition.animateFloat(0f, 1f,
        infiniteRepeatable(tween(2300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    else remember { mutableFloatStateOf(0f) }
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
    var fromScale by remember { mutableFloatStateOf(1f) }
    var body by remember { mutableStateOf<Pair<Offset, Float>?>(null) }
    val reach = with(LocalDensity.current) { 60.dp.toPx() }

    suspend fun blinkOnce(slow: Boolean = false) {
        blink.animateTo(0f, tween(if (slow) 140 else 75, easing = FastOutLinearInEasing))
        blink.animateTo(1f, tween(if (slow) 260 else 150, easing = LinearOutSlowInEasing))
    }
    suspend fun bounce() {
        squash.animateTo(.9f, tween(110, easing = FastOutSlowInEasing))
        scope.launch { squash.animateTo(1f, spring(.38f, 420f)) }
        hop.animateTo(-14f, tween(180, easing = FastOutSlowInEasing))
        hop.animateTo(0f, spring(.45f, 520f))
    }
    fun react(face: Face, hold: Long, jump: Boolean = false, dizzyFit: Boolean = false) {
        if (!alive) return
        reactionJob?.cancel()
        reactionJob = scope.launch {
            reaction = face
            if (Random.nextBoolean()) launch { blinkOnce() }
            if (jump) bounce()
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
            // A small stretch as it comes round.
            squash.animateTo(1.06f, tween(260, easing = FastOutSlowInEasing))
            squash.animateTo(1f, spring(.5f, 300f))
        }
    }

    LaunchedEffect(asleep, motion) { if (!motion) doze.snapTo(0f) else doze.animateTo(if (asleep) 1f else 0f, tween(if (asleep) 2600 else 500, easing = FastOutSlowInEasing)) }

    val face = reaction ?: when {
        activity == BotActivity.Processing -> Thinking
        activity == BotActivity.Generating -> Talk
        asleep -> Sleepy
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
            appear.animateTo(1f, spring(.7f, 120f))
            if (interactive) react(Happy, 1400, jump = true)
        }
        // Runs once: keyed on the layout it restarted on every relayout while Home settled, and never let go of the splash.
        if (arriving && handoff != null) LaunchedEffect(Unit) {
            val arrival = snapshotFlow { handoff.arrival }.filterNotNull().first()
            val (mine, width) = snapshotFlow { body }.filterNotNull().first()
            // Draw exactly over the opening bot for one frame, let the opening screen go, then glide home.
            from = arrival.center - mine
            fromScale = arrival.width / width
            arrive.snapTo(0f)
            withFrameNanos { }
            withFrameNanos { }
            arrival.shown()
            handoff.awaiting = false
            handoff.arrival = null
            launch { delay(380); react(Happy, 1400, jump = true) }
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
        LaunchedEffect(activity) {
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
                    scope.launch { lean.animateTo((dx * 6f).coerceIn(-6f, 6f), spring(.4f, 120f)) }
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
                val a = arrive.value
                if (a < 1f) {
                    val u = min(size.width / 180f, size.height / 160f)
                    transformOrigin = TransformOrigin((size.width / 2) / size.width, ((size.height - 160f * u) / 2 + 82.25f * u) / size.height)
                    scaleX = fromScale + (1f - fromScale) * a
                    scaleY = scaleX
                    translationX = from.x * (1f - a)
                    translationY = from.y * (1f - a)
                }
            }
            .onGloballyPositioned {
                center = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                val u = min(it.size.width / 180f, it.size.height / 160f)
                // The body's bounding-box centre and width, in window pixels: what the opening animation lines up with.
                body = it.positionInWindow() + Offset(it.size.width / 2f, (it.size.height - 160f * u) / 2 + 82.25f * u) to 96f * u
            }
            .then(if (!alive) Modifier else Modifier.pointerInput(Unit) {
                detectTapGestures {
                    wake()
                    // Each tap shows the next feeling, so it never repeats twice in a row.
                    when (val feeling = TapReactions[taps++ % TapReactions.size]) {
                        Delighted -> react(feeling, 1300, jump = true)
                        Adoring -> react(feeling, 1600, jump = true)
                        Giggle -> {
                            react(feeling, 1200)
                            scope.launch { giggle.snapTo(0f); giggle.animateTo(1f, tween(1000, easing = LinearEasing)) }
                        }
                        else -> react(feeling, 1500)
                    }
                }
            }),
    ) {
        val unit = min(size.width / 180f, size.height / 160f)
        val f = morph.current()
        val c = clock.value
        val b = breath.value
        val g = (look.value + follow.value + saccade.value + focus.value).let { Offset(it.x.coerceIn(-1f, 1f), it.y.coerceIn(-1f, 1f)) }
        val loading = if (activity == BotActivity.LoadingModel) (sin(2 * PI * 2 * c).toFloat() * .5f + .5f) else 0f
        val talking = activity == BotActivity.Generating && f.barW > .5f
        val spin = dizzy.value
        val wobble = if (reaction === Dizzy) sin(spin * 6 * PI).toFloat() * 11f * (1f - spin) else 0f
        translate((size.width - 180f * unit) / 2, (size.height - 160f * unit) / 2) {
            scale(unit, Offset.Zero) {
                val bob = (if (talking) sin(2 * PI * 6 * c).toFloat() * .8f else 0f) +
                    // Asleep: a slow float up and down, one breath of air per loop.
                    sin(2 * PI * c).toFloat() * 5f * doze.value +
                    // Giggling: quick little hops that fade out.
                    (if (reaction === Giggle) -abs(sin(giggle.value * 7 * PI).toFloat()) * 3.5f * (1f - giggle.value) else 0f)
                translate(g.x * 1.5f, hop.value + (1f - appear.value) * 40f + f.sink + bob) {
                    rotate(f.tilt + lean.value + g.x * 2.5f + wobble, Offset(90f, 82f)) {
                        // Breathing; loading a model swells the whole silhouette in and out.
                        val swell = 1f + .02f * b + .05f * loading
                        scale((2f - squash.value) * (1f + .01f * loading - .01f * b), squash.value * swell, Offset(90f, 130f)) {
                            drawPath(body(f.stretch + loading * .8f), ink)
                            val ex = g.x * 7f * (1f - f.dots)
                            val ey = g.y * 5f * (1f - f.dots) + (1f - blink.value) * 1.2f
                            val wave = { i: Int -> if (f.dots > .01f) -3.5f * f.dots * max(0f, sin(2 * PI * 5 * c - i * .9).toFloat()) else 0f }
                            eye(f.left, cut, blink.value, Offset(ex, ey + wave(0)))
                            eye(f.right, cut, blink.value, Offset(ex, ey + wave(2)))
                            if (f.blush > .01f) for (cx in listOf(56f, 124f)) {
                                drawOval(Blush.copy(alpha = .55f * f.blush), Offset(cx - 8f + ex * .5f, 90f + ey), Size(16f, 8f))
                            }
                            if (f.dots > .01f) drawCircle(cut, 5f * f.dots, Offset(90f, 80f + wave(1)))
                            val mx = 90f + g.x * 3.5f
                            if (f.mouthW > .5f) drawPath(Path().apply {
                                moveTo(mx - f.mouthW / 2, f.mouthY + ey)
                                quadraticTo(mx, f.mouthY + ey + 2 * f.smile, mx + f.mouthW / 2, f.mouthY + ey)
                            }, cut, style = Stroke(f.mouthStroke, cap = StrokeCap.Round))
                            if (f.mouthO > .3f) drawCircle(cut, f.mouthO, Offset(mx, f.mouthY + ey))
                            if (f.barW > .5f) {
                                // Speaking: the mouth opens and closes in an uneven, speech-like rhythm.
                                val open = if (talking) .45f + .55f * abs(sin(2 * PI * 11 * c).toFloat() + .6f * sin(2 * PI * 17 * c + 1).toFloat()) / 1.6f else 1f
                                val bh = f.barH * open
                                drawRoundRect(cut, Offset(mx - f.barW / 2, f.mouthY + ey - bh / 2), Size(f.barW, bh), CornerRadius(min(4f, bh / 2)))
                            }
                        }
                    }
                    if (reaction === Starstruck) for (k in 0..1) {
                        // Two twinkles by the head, pulsing out of step.
                        val pulse = (sin(2 * PI * 3 * c + k * PI).toFloat() * .5f + .5f)
                        sparkle(ink.copy(alpha = .4f + .6f * pulse), Offset(if (k == 0) 34f else 146f, if (k == 0) 34f else 22f), 5f + 3f * pulse)
                    }
                    if (reaction === Dizzy) for (k in 0..2) {
                        // Little stars circling the head.
                        val angle = spin * 4 * PI + k * 2 * PI / 3
                        val at = Offset(90f + cos(angle).toFloat() * 40f, 30f + sin(angle).toFloat() * 7f)
                        sparkle(ink.copy(alpha = 1f - spin * spin), at, 6f + 1.5f * sin(angle).toFloat())
                    }
                }
            }
        }
    }
}

/** The bot's silhouette from the expression sheet; [stretch] raises the dome, as when it thinks. */
private fun body(stretch: Float) = Path().apply {
    val top = 20f - 8f * stretch
    val shoulder = 78f - 2f * stretch
    val low = 110f + 2f * stretch
    val base = 130f + 2f * stretch
    moveTo(42f, low); lineTo(42f, shoulder)
    cubicTo(42f, top, 138f, top, 138f, shoulder)
    lineTo(138f, low); quadraticTo(138f, base, 118f, base)
    lineTo(62f, base); quadraticTo(42f, base, 42f, low); close()
}

/** An eye that can be an open capsule, a closed arc or an x, blending between them. */
private fun DrawScope.eye(e: Eye, color: Color, blink: Float, shift: Offset) {
    val x = e.x + shift.x
    val y = e.y + shift.y
    val open = e.open * blink
    val shown = ((open - .12f) / .25f).coerceIn(0f, 1f)
    val special = (e.heart + e.star).coerceIn(0f, 1f)
    val solid = shown * (1f - e.cross) * (1f - special)
    if (solid > 0f) {
        val h = max(e.w * .45f, e.h * open)
        drawRoundRect(color.copy(alpha = color.alpha * solid), Offset(x - e.w / 2, y - h / 2), Size(e.w, h), CornerRadius(e.w / 2))
    }
    val closed = (1f - shown) * (1f - e.cross) * (1f - special)
    if (e.heart > .01f) drawPath(heart(Offset(x, y), e.w * (.6f + .4f * e.heart)), color.copy(alpha = color.alpha * e.heart))
    if (e.star > .01f) sparkle(color.copy(alpha = color.alpha * e.star), Offset(x, y), e.w * .62f * (.6f + .4f * e.star))
    if (closed > 0f) {
        val half = e.w * .8f
        // A blink closes onto a gentle downward lid; a smile or sleep uses the face's own bend.
        val bend = if (e.open > .5f) -1.5f else e.curve
        drawPath(Path().apply {
            moveTo(x - half, y); quadraticTo(x, y - 2 * bend, x + half, y)
        }, color.copy(alpha = color.alpha * closed), style = Stroke(e.stroke, cap = StrokeCap.Round))
    }
    if (e.cross > 0f) {
        val s = 6f
        val tint = color.copy(alpha = color.alpha * e.cross)
        drawPath(Path().apply { moveTo(x - s, y - s); lineTo(x + s, y + s); moveTo(x + s, y - s); lineTo(x - s, y + s) },
            tint, style = Stroke(5f, cap = StrokeCap.Round))
    }
}

/** A rounded heart of width [size], centred on [c]. */
private fun heart(c: Offset, size: Float) = Path().apply {
    val s = size / 2
    moveTo(c.x, c.y + s * .9f)
    cubicTo(c.x - s * 1.3f, c.y + s * .05f, c.x - s * .95f, c.y - s * 1.05f, c.x, c.y - s * .4f)
    cubicTo(c.x + s * .95f, c.y - s * 1.05f, c.x + s * 1.3f, c.y + s * .05f, c.x, c.y + s * .9f)
    close()
}

/** Rosy cheeks: the one colour on the bot, kept soft. */
private val Blush = Color(0xFFFF7A9A)

/** A four-point twinkle. */
private fun DrawScope.sparkle(color: Color, center: Offset, size: Float) {
    val i = size * .3f
    drawPath(Path().apply {
        moveTo(center.x, center.y - size); lineTo(center.x + i, center.y - i); lineTo(center.x + size, center.y)
        lineTo(center.x + i, center.y + i); lineTo(center.x, center.y + size); lineTo(center.x - i, center.y + i)
        lineTo(center.x - size, center.y); lineTo(center.x - i, center.y - i); close()
    }, color)
}
