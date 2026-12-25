package com.allniteco.nitelm.ui

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.os.Build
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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

/**
 * NiteLM Live: a spoken conversation with your voice companion, entirely on the device. It listens all the time, answers when you
 * pause, and stops the moment you talk over it. Turns are saved in the current conversation like typed messages.
 * The microphone runs only while this screen is in front.
 */
@Composable
internal fun LiveScreen(state: UiState, vm: NiteViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var bangla by rememberSaveable { mutableStateOf(false) }
    var granted by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.RECORD_AUDIO) }
    BackHandler(onBack = onClose)
    val missing = remember(bangla) { LiveVoice.missing(context, bangla) }
    val main = remember { Handler(Looper.getMainLooper()) }
    /** A session that ended by itself is only replaced when the person taps Resume. */
    var attempt by remember { mutableIntStateOf(0) }

    val (voice, turns) = remember(bangla, granted, missing, attempt) {
        val turns = LiveTurns()
        val voice = if (!granted || missing != null) null else LiveVoice(context, bangla,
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
        if (vm.sendLive(text, bangla, turns.replacing)) { turns.awaitingAnswer = true; turns.spoken = 0 } else voice?.finishAnswer()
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

    val companion = VoiceCompanion.named(state.companion)
    val dark = LocalDarkAppearance.current
    val view = LocalView.current
    // The app's reduced-motion setting, or animations turned off for the whole phone.
    val reduced = state.preferences.reducedMotion || remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    // Low-memory phones and Android before 13 get the drawn smoke instead of the shader.
    val simple = remember { context.getSystemService(ActivityManager::class.java).isLowRamDevice || Build.VERSION.SDK_INT < 33 }
    var muted by remember(voice) { mutableStateOf(false) }
    val ended = live == LiveState.Ended
    val mood = when {
        muted -> LiveMood.Held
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
    LaunchedEffect(voice, reduced) {
        if (reduced) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            val v = voice
            val speaking = v?.state?.value == LiveState.Speaking
            val sound = if (v == null) 0f else if (speaking) v.outputLevel else v.inputLevel
            val hz = if (v == null) 0f else if (speaking) v.outputPitch else v.inputPitch
            motion.step(if (last == 0L) 0f else (now - last) / 1e9f, sound, currentMood, hz)
            last = now
        }
    }
    LaunchedEffect(reduced, mood) { if (reduced) motion.still(mood) }
    // Immersive: the system bars step aside for Live and come back with a swipe, and when Live ends.
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    val status = when {
        !granted -> "NiteLM Live needs the microphone"
        missing != null -> "Voice models for ${if (bangla) "Bangla" else "English"} aren't installed on this device"
        turns.problem != null -> turns.problem!!
        muted -> "On hold"
        else -> when (live) {
            LiveState.Loading -> "Getting ready"
            LiveState.Listening -> "Listening"
            LiveState.Hearing -> "Listening"
            LiveState.Thinking -> "Thinking"
            LiveState.Speaking -> "Speak anytime to interrupt"
            LiveState.Ended -> "Paused"
        }
    }
    val answer = turns.answerId?.let { preview.takeIf { state.streamingId == turns.answerId } }
        ?: state.active?.messages?.lastOrNull()?.takeIf { !it.user && turns.heard != null }?.text
    val ink = colors.onBackground
    val stage = stageColor(companion, dark, colors.background)

    // Arrival: the smoke rises in, the companion springs up into place, then the controls settle from below.
    val arrive = remember { Animatable(if (reduced) 1f else 0f) }
    val controls = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        launch { arrive.animateTo(1f, spring(dampingRatio = .72f, stiffness = Spring.StiffnessLow)) }
        delay(160)
        controls.animateTo(1f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow))
    }

    Box(Modifier.fillMaxSize().background(stage)) {
        LiveSmoke(Modifier.fillMaxSize().graphicsLayer { alpha = arrive.value.coerceIn(0f, 1f) }, companion, motion, dark, simple)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val figure = (maxHeight * .24f).coerceIn(96.dp, 168.dp)
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("NiteLM Live", style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = .62f))
                    TextButton({ bangla = !bangla }, Modifier.heightIn(min = 48.dp)) {
                        Text(if (bangla) "বাংলা" else "English", style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = .8f))
                    }
                }
                Spacer(Modifier.weight(.6f))
                val press = remember { MutableInteractionSource() }
                val pressed by press.collectIsPressedAsState()
                val squeeze by animateFloatAsState(if (pressed) .92f else 1f, spring(dampingRatio = .6f, stiffness = Spring.StiffnessMedium), label = "companion press")
                LiveCompanion(
                    Modifier.size(figure)
                        .graphicsLayer {
                            val a = arrive.value
                            scaleX = (.6f + .4f * a) * squeeze; scaleY = (.6f + .4f * a) * squeeze
                            translationY = (1f - a) * 40.dp.toPx(); alpha = a.coerceIn(0f, 1f)
                        }
                        .clip(CircleShape)
                        .clickable(press, indication = null, onClickLabel = "Interrupt") { voice?.interrupt() }
                        .semantics { contentDescription = "${companion.name}, your voice companion" },
                    companion, motion,
                )
                AnimatedContent(status, Modifier.padding(top = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    transitionSpec = {
                        if (reduced) EnterTransition.None togetherWith ExitTransition.None
                        else (fadeIn(tween(260, 60)) + slideInVertically(tween(320)) { it / 3 }) togetherWith
                            (fadeOut(tween(160)) + slideOutVertically(tween(220)) { -it / 3 })
                    }, label = "status") { text ->
                    // Large and tightly tracked, as display text is on iOS.
                    Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-.4).sp),
                        color = ink, textAlign = TextAlign.Center)
                }
                // Live transcript: what was heard, and the answer as it is spoken.
                Column(Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    turns.heard?.let { Text(it, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp), color = ink.copy(alpha = .55f), textAlign = TextAlign.Center) }
                    answer?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, color = ink, textAlign = TextAlign.Center)
                    }
                }
                if (!granted) TextButton({ permission.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone") }
                Row(Modifier.padding(top = 12.dp, bottom = 20.dp).graphicsLayer {
                    alpha = controls.value; translationY = (1f - controls.value) * 28.dp.toPx()
                }, horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                    LiveControl(if (muted || ended) "Resume" else "Hold", if (muted || ended) NiteIcons.Play else NiteIcons.Pause,
                        if (dark) Color.White.copy(alpha = .14f) else Color.Black.copy(alpha = .07f), ink, enabled = voice != null) {
                        if (ended) {
                            granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            attempt++
                        } else { muted = !muted; voice?.muted = muted }
                    }
                    LiveControl("End", NiteIcons.Close, Color(0xFFE5484D), Color.White, onClick = onClose)
                }
            }
        }
    }
}

/** A round Live control with its name under it; the whole column is one button for TalkBack. */
@Composable
private fun LiveControl(label: String, icon: ImageVector, container: Color, content: Color, enabled: Boolean = true,
    onClick: () -> Unit) {
    val view = LocalView.current
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // Feedback on touch-down: the button gives a little under the finger and springs back.
    val scale by animateFloatAsState(if (pressed) .9f else 1f, spring(dampingRatio = .55f, stiffness = Spring.StiffnessMedium), label = "press")
    Column(Modifier.clip(RoundedCornerShape(20.dp))
        .clickable(press, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label) {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); onClick()
        }
        .semantics(mergeDescendants = true) { contentDescription = label }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val fill = container.copy(alpha = if (enabled) container.alpha else container.alpha * .5f)
        // Glass: a slightly lighter top and a hairline that catches the light, over whatever smoke is behind.
        Box(Modifier.size(72.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
            .background(Brush.verticalGradient(listOf(lerp(fill, Color.White.copy(alpha = fill.alpha), .12f), fill)))
            .border(.75.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .28f), Color.White.copy(alpha = .04f))), CircleShape),
            contentAlignment = Alignment.Center) {
            Crossfade(icon, label = "icon") { Icon(it, null, Modifier.size(28.dp), tint = content.copy(alpha = if (enabled) 1f else .4f)) }
        }
        Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = .72f))
    }
}
