package com.allniteco.nitelm.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import android.view.HapticFeedbackConstants
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.allniteco.nitelm.core.LiveState
import com.allniteco.nitelm.core.LiveVoice
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.UiState
import com.allniteco.nitelm.core.nextUtterance

/**
 * What one voice session heard and is answering. Every session gets its own, so whatever an older one still reports
 * cannot reach the conversation of the next.
 */
@Stable
private class LiveTurns {
    var problem by mutableStateOf<String?>(null)
    /** The answer being spoken, by message id, and how much of it has been handed to the voice. */
    var answerId by mutableStateOf<String?>(null)
    var awaitingAnswer by mutableStateOf(false)
    var spoken by mutableIntStateOf(0)
    var heard by mutableStateOf<String?>(null)
    var pending by mutableStateOf<String?>(null)
    /** [pending] continues the turn already sent, and takes its place. */
    var replacing by mutableStateOf(false)
}

/** The voice speaks English only for now: LiveVoice's `bangla` stays false. */
private const val ENGLISH = false

/**
 * NiteLM Live: a spoken conversation, entirely on the device. It listens all the time, answers when you
 * pause, and stops the moment you talk over it. Turns are saved in the current conversation like typed messages.
 * The microphone runs only while this screen is in front.
 */
@Composable
internal fun LiveScreen(state: UiState, vm: NiteViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.RECORD_AUDIO) }
    BackHandler(onBack = onClose)
    val missing = remember { LiveVoice.missing(context, ENGLISH) }
    val main = remember { Handler(Looper.getMainLooper()) }
    /** A session that ended by itself is only replaced when the person taps Resume. */
    var attempt by remember { mutableIntStateOf(0) }

    val (voice, turns) = remember(granted, missing, attempt) {
        val turns = LiveTurns()
        val voice = if (!granted || missing != null) null else LiveVoice(context, ENGLISH,
            onHeard = { text -> turns.pending = text; turns.replacing = false; turns.heard = text },
            onInterrupt = { turns.answerId = null; turns.awaitingAnswer = false; vm.stop() },
            onError = { message -> turns.problem = message },
            // Not sent yet: the continuation simply grows the waiting turn.
            onContinued = { text -> if (turns.pending == null) turns.replacing = true; turns.pending = text; turns.heard = text },
            onEnded = { reason ->
                turns.problem = reason
                turns.pending = null; turns.answerId = null; turns.awaitingAnswer = false
                vm.stopLive()
            },
            callbacks = { main.post(it) })
        voice to turns
    }
    DisposableEffect(voice) {
        if (voice != null && !LiveVoice.hasMemory(context)) turns.problem = "Memory is low: close other apps if NiteLM Live is slow"
        voice?.start()
        onDispose { voice?.stop(); vm.stopLive() }
    }
    // Privacy: leaving the app ends the session, so the microphone is never open in the background. Stopped here, not by
    // onClose alone: Compose does not recompose a stopped activity, so the effect above would wait for its return.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { voice?.stop(); vm.stopLive(); onClose() }
    val live = voice?.state?.collectAsState()?.value ?: LiveState.Loading

    // A finished turn is sent as soon as the previous answer has stopped.
    LaunchedEffect(turns, turns.pending, state.generating, state.canSend) {
        val text = turns.pending ?: return@LaunchedEffect
        if (state.generating) return@LaunchedEffect
        turns.pending = null
        if (vm.sendLive(text, ENGLISH, turns.replacing)) { turns.awaitingAnswer = true; turns.spoken = 0 } else voice?.finishAnswer()
    }
    LaunchedEffect(turns, state.streamingId) {
        if (turns.awaitingAnswer && state.streamingId != null) { turns.answerId = state.streamingId; turns.awaitingAnswer = false; turns.spoken = 0 }
    }
    // Each sentence is spoken as soon as it has been written (and passed review).
    val preview by vm.streamingPreview.collectAsState()
    LaunchedEffect(turns, preview, turns.answerId) {
        if (turns.answerId == null || state.streamingId != turns.answerId) return@LaunchedEffect
        while (true) {
            val (piece, end) = nextUtterance(preview, turns.spoken, final = false) ?: break
            voice?.speak(piece)
            turns.spoken = end
        }
    }
    LaunchedEffect(turns, state.generating) {
        val id = turns.answerId ?: return@LaunchedEffect
        if (state.generating) return@LaunchedEffect
        val text = state.active?.messages?.firstOrNull { it.id == id }?.text.orEmpty()
        nextUtterance(text, turns.spoken, final = true)?.let { voice?.speak(it.first) }
        voice?.finishAnswer()
        turns.answerId = null
    }

    val reduced = stillStage(state)
    /** On hold: nothing is heard and nothing is said. [micOff] alone lets the answer go on. */
    var paused by remember(voice) { mutableStateOf(false) }
    var micOff by remember(voice) { mutableStateOf(false) }
    LaunchedEffect(voice, paused, micOff) { voice?.muted = paused || micOff }
    var captions by rememberSaveable { mutableStateOf(false) }
    val ended = live == LiveState.Ended
    val mood = when {
        paused -> LiveMood.Held
        else -> when (live) {
            LiveState.Loading -> LiveMood.Waiting
            LiveState.Listening -> LiveMood.Listening
            LiveState.Hearing -> LiveMood.Hearing
            LiveState.Thinking -> LiveMood.Thinking
            LiveState.Speaking -> LiveMood.Speaking
            LiveState.Ended -> LiveMood.Held
        }
    }
    val motion = remember { LiveMotion() }
    val currentMood by rememberUpdatedState(mood)
    // The smoke follows whoever is talking: the microphone, or NiteLM's own voice while it speaks.
    RunSmoke(motion, { currentMood }, voice, reduced) {
        when {
            voice == null -> 0f to 0f
            voice.state.value == LiveState.Speaking -> voice.outputLevel to voice.outputPitch
            else -> voice.inputLevel to voice.inputPitch
        }
    }
    HideSystemBars()
    val problem = when {
        !granted -> "NiteLM Live needs the microphone"
        missing != null -> "Voice models for English aren't installed on this device"
        else -> turns.problem
    }
    val status = when {
        !granted -> "Microphone off"
        missing != null -> "Unavailable"
        paused || ended -> "Paused"
        micOff && live != LiveState.Speaking && live != LiveState.Thinking -> "Muted"
        live == LiveState.Loading -> "Getting ready"
        live == LiveState.Thinking -> "Thinking"
        live == LiveState.Speaking -> "Speaking"
        else -> "Listening"
    }
    val answer = turns.answerId?.let { preview.takeIf { state.streamingId == turns.answerId } }
        ?: state.active?.messages?.lastOrNull()?.takeIf { !it.user && turns.heard != null }?.text
    val tint = Tint.named(state.tint)

    // Arrival: light runs round the edge of the screen from the bottom while the glass rises into place, then the
    // controls settle from below.
    val edge = remember { Animatable(if (reduced) 1f else 0f) }
    val arrive = remember { Animatable(if (reduced) 1f else 0f) }
    val controls = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        launch { arrive.animateTo(1f, spring(dampingRatio = .82f, stiffness = 110f)) }
        launch { edge.animateTo(1f, tween(1250, easing = CubicBezierEasing(.45f, .05f, .25f, 1f))) }
        delay(380)
        controls.animateTo(1f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow))
    }

    val answering = live == LiveState.Speaking || live == LiveState.Thinking
    // Behind the controls, not around them: a screen reader still reads each on its own.
    val interrupt = if (!answering) Modifier else Modifier
        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { voice?.interrupt() }
        .semantics { contentDescription = "Interrupt NiteLM" }
    // The whole screen is Live's: no touch, and no screen reader, reaches the chat behind it.
    Box(Modifier.fillMaxSize().background(StageBlack).pointerInput(Unit) {}.semantics { paneTitle = "NiteLM Live" }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Words need room: the glass makes way for them, and comes back.
            val words = captions && !ended || problem != null
            val aside by animateFloatAsState(if (words) 1f else 0f, if (reduced) snap() else spring(dampingRatio = .85f, stiffness = 160f), label = "aside")
            val tall = maxHeight
            val side = minOf(maxWidth * 1.02f, maxHeight * .52f)
            LiveStage(Modifier.fillMaxSize().then(interrupt), tint, motion, { edge.value }, Modifier.size(side).graphicsLayer {
                val a = arrive.value
                val s = (.35f + .65f * a) * (1f - .42f * aside)
                scaleX = s; scaleY = s
                alpha = (a * 1.6f).coerceIn(0f, 1f)
                translationY = tall.toPx() * ((1f - a) * .32f - .06f - .19f * aside)
            })
        }
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val low = maxHeight < 520.dp
            AnimatedContent(status, Modifier.align(Alignment.BottomCenter).padding(bottom = if (low) 100.dp else 148.dp)
                .graphicsLayer { alpha = controls.value }.semantics { liveRegion = LiveRegionMode.Polite },
                transitionSpec = {
                    if (reduced) EnterTransition.None togetherWith ExitTransition.None
                    else (fadeIn(tween(260, 60)) + slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it / 3 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(200)) { -it / 3 })
                }, label = "status") {
                Text(it, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = (-.2).sp), color = Quiet)
            }
            val card = when {
                problem != null -> (if (granted && missing == null) "NiteLM Live" else "Microphone".takeIf { !granted } ?: "Voice models") to problem
                !captions || ended -> null
                !answer.isNullOrBlank() -> "NiteLM" to answer
                turns.heard != null -> "You" to turns.heard!!
                else -> "Captions" to "What you and NiteLM say appears here."
            }
            if (card != null) LiveCard(card.first, card.second, tint, Modifier.align(Alignment.BottomCenter)
                .padding(start = 28.dp, end = 28.dp, bottom = if (low) 140.dp else 204.dp).widthIn(max = 520.dp).heightIn(max = maxHeight * .38f)) {
                if (!granted) TextButton({ permission.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone", color = Color.White) }
            }
            // Equal circles in one row: the ones that are on are white.
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = if (low) 16.dp else 36.dp)
                .graphicsLayer { alpha = controls.value; translationY = (1f - controls.value) * 28.dp.toPx() },
                horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                val round = Modifier.size(62.dp)
                LiveControl("Captions", NiteIcons.Captions, round, 25.dp,
                    if (captions) Color.White else Glass, if (captions) Color.Black else Color.White, on = captions) {
                    if (problem != null && problem == turns.problem && !ended) turns.problem = null else captions = !captions
                }
                if (ended) {
                    LiveControl("Resume", NiteIcons.Play, round, 26.dp, Color.White, Color.Black) {
                        granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        attempt++
                    }
                } else {
                    LiveControl(if (paused) "Resume" else "Pause", if (paused) NiteIcons.Play else NiteIcons.Pause,
                        round, 26.dp, if (paused) Color.White else Glass, if (paused) Color.Black else Color.White, enabled = voice != null) {
                        paused = !paused
                        if (paused) voice?.interrupt()
                    }
                    val hears = granted && !micOff
                    LiveControl(if (hears) "Mute microphone" else "Turn on microphone", if (hears) NiteIcons.Mic else NiteIcons.MicOff,
                        round, 26.dp, if (hears) Glass else Color.White, if (hears) Color.White else Color.Black, enabled = missing == null) {
                        if (!granted) permission.launch(Manifest.permission.RECORD_AUDIO) else micOff = !micOff
                    }
                }
                LiveControl("End", NiteIcons.Close, round, 26.dp, Color(0xFFE5484D), Color.White, onClick = onClose)
            }
        }
    }
}

/** The app's reduced-motion setting, or animations turned off for the whole phone. */
@Composable
internal fun stillStage(state: UiState): Boolean {
    val context = LocalContext.current
    return state.preferences.reducedMotion || remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** Immersive: the system bars step aside for the stage and come back with a swipe, and when it closes. */
@Composable
internal fun HideSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

internal val Glass = Color.White.copy(alpha = .14f)
internal val Quiet = Color.White.copy(alpha = .66f)

/** What was said, or what is wrong: large, plain words under the glass. */
@Composable
internal fun LiveCard(label: String, text: String, tint: Tint, modifier: Modifier, action: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    // The newest words stay in view, until the person scrolls back to read.
    LaunchedEffect(scroll) {
        var end = 0
        snapshotFlow { scroll.maxValue }.collect { max ->
            if (max != Int.MAX_VALUE) { if (scroll.value >= end - 8) scroll.scrollTo(max); end = max }
        }
    }
    Column(modifier.fillMaxWidth().fadedEdges(scroll, 56.dp).verticalScroll(scroll)) {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = tint.dark)
        // A new speaker's words start afresh.
        key(label) { CompositionLocalProvider(LocalWriting provides !LocalReducedMotion.current) { MarkupText(text, modifier = Modifier.padding(top = 5.dp), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 29.sp, letterSpacing = (-.4).sp), color = Color.White) } }
        action()
    }
}

/** A Live control: an icon on a glass circle that gives a little under the finger and springs back. */
@Composable
internal fun LiveControl(label: String, icon: ImageVector, modifier: Modifier, iconSize: Dp, container: Color, content: Color,
    enabled: Boolean = true, on: Boolean? = null, onClick: () -> Unit) {
    val view = LocalView.current
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .93f else 1f, spring(dampingRatio = .7f, stiffness = Spring.StiffnessMedium), label = "press")
    val faded = if (enabled) 1f else .45f
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = faded }.clip(CircleShape).background(container)
        .clickable(press, indication = null, enabled = enabled, role = Role.Button) {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); onClick()
        }
        .semantics(mergeDescendants = true) { contentDescription = label; if (on != null) toggleableState = ToggleableState(on) },
        contentAlignment = Alignment.Center) {
        Crossfade(icon, label = "icon") { Icon(it, null, Modifier.size(iconSize), tint = content) }
    }
}
