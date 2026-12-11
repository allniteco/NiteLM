package com.allniteco.nitelm.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.allniteco.nitelm.BuildConfig
import com.allniteco.nitelm.core.LiveState
import com.allniteco.nitelm.core.LiveVoice
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.UiState
import com.allniteco.nitelm.core.nextUtterance

/**
 * NiteLM Live: a spoken conversation with the voice orb, entirely on the device. It listens all the time, answers when you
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
    // Privacy: leaving the app ends the session, so the microphone is never open in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onClose() }

    val missing = remember(bangla) { LiveVoice.missing(context, bangla) }
    var problem by remember { mutableStateOf<String?>(null) }
    /** The answer being spoken, by message id, and how much of it has been handed to the voice. */
    var answerId by remember { mutableStateOf<String?>(null) }
    var awaitingAnswer by remember { mutableStateOf(false) }
    var spoken by remember { mutableIntStateOf(0) }
    var heard by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    /** [pending] continues the turn already sent, and takes its place. */
    var replacing by remember { mutableStateOf(false) }
    val main = remember { Handler(Looper.getMainLooper()) }

    val voice = remember(bangla, granted, missing) {
        if (!granted || missing != null) null else LiveVoice(context, bangla,
            onHeard = { text -> main.post { pending = text; replacing = false; heard = text } },
            onInterrupt = { main.post { answerId = null; awaitingAnswer = false; vm.stop() } },
            onError = { message -> main.post { problem = message } },
            // Not sent yet: the continuation simply grows the waiting turn.
            onContinued = { text -> main.post { if (pending == null) replacing = true; pending = text; heard = text } })
    }
    DisposableEffect(voice) {
        problem = null
        if (voice != null && !LiveVoice.hasMemory(context)) problem = "Memory is low: close other apps if NiteLM Live is slow"
        voice?.start()
        onDispose { voice?.stop(); vm.stop() }
    }
    val live = voice?.state?.collectAsState()?.value ?: LiveState.Loading
    val metrics = voice?.metrics?.collectAsState()?.value

    // A finished turn is sent as soon as the previous answer has stopped.
    LaunchedEffect(pending, state.generating, state.canSend) {
        val text = pending ?: return@LaunchedEffect
        if (state.generating) return@LaunchedEffect
        pending = null
        if (vm.sendLive(text, bangla, replacing)) { awaitingAnswer = true; spoken = 0 } else voice?.finishAnswer()
    }
    LaunchedEffect(state.streamingId) {
        if (awaitingAnswer && state.streamingId != null) { answerId = state.streamingId; awaitingAnswer = false; spoken = 0 }
    }
    // Each sentence is spoken as soon as it has been written (and passed review).
    val preview by vm.streamingPreview.collectAsState()
    LaunchedEffect(preview, answerId) {
        if (answerId == null || state.streamingId != answerId) return@LaunchedEffect
        while (true) {
            val (piece, end) = nextUtterance(preview, spoken, final = false) ?: break
            voice?.speak(piece)
            spoken = end
        }
    }
    LaunchedEffect(state.generating) {
        val id = answerId ?: return@LaunchedEffect
        if (state.generating) return@LaunchedEffect
        val text = state.active?.messages?.firstOrNull { it.id == id }?.text.orEmpty()
        nextUtterance(text, spoken, final = true)?.let { voice?.speak(it.first) }
        voice?.finishAnswer()
        answerId = null
    }

    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(voice) {
        val v = voice ?: return@LaunchedEffect
        while (true) withFrameNanos {
            val target = if (v.state.value == LiveState.Speaking) v.outputLevel else v.inputLevel
            level += (target - level) * if (target > level) .5f else .15f
        }
    }
    var muted by remember(voice) { mutableStateOf(false) }
    val mood = when (live) {
        LiveState.Loading -> OrbMood.Resting
        LiveState.Listening, LiveState.Hearing -> OrbMood.Listening
        LiveState.Thinking -> OrbMood.Thinking
        LiveState.Speaking -> OrbMood.Speaking
    }
    val status = when {
        !granted -> "NiteLM Live needs the microphone"
        missing != null -> "Voice models for ${if (bangla) "Bangla" else "English"} aren't installed on this device"
        problem != null -> problem!!
        muted -> "Microphone off"
        else -> when (live) {
            LiveState.Loading -> "Getting ready"
            LiveState.Listening -> "Listening"
            LiveState.Hearing -> "Listening"
            LiveState.Thinking -> "Thinking"
            LiveState.Speaking -> "Speak anytime to interrupt"
        }
    }
    val answer = answerId?.let { preview.takeIf { state.streamingId == answerId } }
        ?: state.active?.messages?.lastOrNull()?.takeIf { !it.user && heard != null }?.text

    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            LiveOrb(
                Modifier.size(240.dp).clip(CircleShape).clickable(onClickLabel = "Interrupt") { voice?.interrupt() },
                if (muted) OrbMood.Resting else mood, { level }, state.preferences.reducedMotion, OrbTint.named(state.orbColor),
            )
            Text(status, Modifier.padding(top = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            // Live transcript: what was heard, and the answer as it is spoken.
            Column(Modifier.weight(1f).fillMaxWidth().padding(top = 24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                heard?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant) }
                answer?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface) }
            }
            if (BuildConfig.DEBUG && metrics != null) Text(
                listOfNotNull(metrics.loadMs?.let { "load $it" }, metrics.asrMs?.let { "asr $it" },
                    metrics.firstAudioMs?.let { "first audio $it" }, metrics.interruptMs?.let { "interrupt $it" })
                    .joinToString(" · ", postfix = " ms"),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton({ bangla = !bangla }, Modifier.heightIn(min = 48.dp)) {
                    Text(if (bangla) "বাংলা" else "English", style = MaterialTheme.typography.titleMedium)
                }
                FilledIconButton({ muted = !muted; voice?.muted = muted }, Modifier.size(56.dp), enabled = voice != null,
                    shape = CircleShape, colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.surfaceVariant,
                        contentColor = colors.onSurface)) {
                    Icon(if (muted) NiteIcons.MicOff else NiteIcons.Mic, if (muted) "Turn microphone on" else "Turn microphone off")
                }
                FilledIconButton(onClose, Modifier.size(56.dp), shape = CircleShape, colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primary, contentColor = colors.onPrimary)) {
                    Icon(NiteIcons.Close, "End NiteLM Live")
                }
            }
            if (!granted) TextButton({ permission.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone") }
            Spacer(Modifier.height(8.dp))
        }
    }
}
