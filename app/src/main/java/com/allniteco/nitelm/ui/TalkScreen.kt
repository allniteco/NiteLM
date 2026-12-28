package com.allniteco.nitelm.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.allniteco.nitelm.core.AndroidTalkPhone
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.Talk
import com.allniteco.nitelm.core.TalkState
import com.allniteco.nitelm.core.UiState
import kotlinx.coroutines.delay

/**
 * Talk: speak, read the answer as it is written and hear it, then go on speaking. A tap on the orb interrupts.
 * Questions and answers are saved in the current chat like typed ones. See [Talk] for when the microphone is open.
 */
@Composable
internal fun TalkScreen(
    state: UiState, vm: NiteViewModel,
    newPhone: (Context, Boolean, () -> Unit) -> AndroidTalkPhone = ::AndroidTalkPhone,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.RECORD_AUDIO) }
    // Speech leaves the phone only after the person has agreed to it here.
    val offline = remember { AndroidTalkPhone.offline(context) }
    var online by rememberSaveable { mutableStateOf(false) }
    val ready = granted && (offline || online)

    /** The question that waits for the last answer to stop, then whether it has been sent. */
    var pending by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }
    val session = remember(online) {
        var talk: Talk? = null
        val phone = newPhone(context.applicationContext, online) { talk?.stop() }
        phone to Talk(phone, { pending = it }, { pending = null; sent = false; vm.stopLive() }).also { talk = it }
    }
    val (phone, talk) = session
    DisposableEffect(session) { onDispose { talk.stop(); phone.close() } }
    val view = LocalView.current
    DisposableEffect(Unit) {
        vm.talk(true)
        view.keepScreenOn = true
        onDispose { vm.talk(false); view.keepScreenOn = false }
    }
    BackHandler(onBack = onClose)
    // Privacy: leaving the app closes the microphone at once; Compose alone would wait for the return.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { talk.stop(); onClose() }
    // Opening Talk switches the microphone on.
    LaunchedEffect(session, ready) { if (ready && !talk.mic.value) talk.switchMic() }

    val now by talk.state.collectAsState()
    val heard by talk.heard.collectAsState()
    val mic by talk.mic.collectAsState()
    val trouble by talk.problem.collectAsState()
    LaunchedEffect(now) { if (now == TalkState.Listening || now == TalkState.Ready) vm.talk(true) }
    val silent by phone.silent.collectAsState()
    val preview by vm.streamingPreview.collectAsState()

    LaunchedEffect(pending, state.generating) {
        val question = pending ?: return@LaunchedEffect
        if (state.generating) return@LaunchedEffect
        pending = null
        vm.notice(null) // what is shown below is about this question
        if (vm.sendLive(question, bangla = false)) sent = true
        else talk.fail(vm.state.value.notice ?: "NiteLM can't answer yet. Check that a model is installed and chosen.")
    }
    LaunchedEffect(sent, preview, state.streamingId) { if (sent && state.streamingId != null) talk.answer(preview, complete = false) }
    LaunchedEffect(sent, state.generating, state.modelBusy) {
        if (!sent || state.generating || state.modelBusy) return@LaunchedEffect
        val last = vm.state.value.active?.messages?.lastOrNull()
        if (last != null && !last.user && last.text.isNotBlank()) { sent = false; talk.answer(last.text, complete = true); return@LaunchedEffect }
        // Nothing has begun: the model could not be loaded, or the answer failed before its first word.
        if (last == null || last.user) delay(2_000)
        sent = false
        talk.fail(vm.state.value.notice ?: "NiteLM could not answer. Tap the orb to try again.")
    }

    val reduced = stillStage(state)
    HideSystemBars()
    val motion = remember { LiveMotion() }
    val mood by rememberUpdatedState(when (now) {
        TalkState.Ready -> LiveMood.Waiting
        TalkState.Listening -> LiveMood.Listening
        TalkState.Hearing -> LiveMood.Hearing
        TalkState.Thinking -> LiveMood.Thinking
        TalkState.Speaking -> LiveMood.Speaking
    })
    RunSmoke(motion, { mood }, phone, reduced) { phone.level to phone.pitch }
    val arrive = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { arrive.animateTo(1f, spring(dampingRatio = .85f, stiffness = 130f)) }

    // The last answer stays to be read until the next question is heard.
    val answer = if (now == TalkState.Hearing || heard.isEmpty()) "" else preview.takeIf { state.streamingId != null }
        ?: state.active?.messages?.takeLast(2)?.takeIf { it.size == 2 && it[0].text == heard && !it[1].user }?.get(1)?.text.orEmpty()
    val problem = when {
        !granted -> "Talk needs the microphone. It is open only while it is your turn to speak."
        !ready -> "This phone can't turn speech into text by itself. Its speech service may send your voice over the internet."
        else -> trouble
    }
    val status = when {
        !ready -> "Microphone off"
        now == TalkState.Listening || now == TalkState.Hearing -> "Listening"
        now == TalkState.Thinking -> "Thinking"
        now == TalkState.Speaking -> "Tap the orb to interrupt"
        else -> "Microphone off"
    }
    val act = when (now) { TalkState.Ready -> "Speak"; TalkState.Listening, TalkState.Hearing -> "Done speaking"; else -> "Interrupt" }

    // The whole screen is Talk's: no touch, and no screen reader, reaches the chat behind it.
    Box(Modifier.fillMaxSize().background(StageBlack).pointerInput(Unit) {}.semantics { paneTitle = "Talk" }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val aside by animateFloatAsState(if (heard.isNotEmpty() || problem != null) 1f else 0f, if (reduced) snap() else spring(dampingRatio = .85f, stiffness = 160f), label = "aside")
            val tall = maxHeight
            val side = minOf(maxWidth * 1.02f, maxHeight * .52f)
            val tap = if (!ready) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { talk.tap() }
                .semantics { contentDescription = act }
            LiveStage(Modifier.fillMaxSize().then(tap), Tint.named(state.tint), motion, { arrive.value.coerceIn(0f, 1f) }, Modifier.size(side).graphicsLayer {
                val a = arrive.value
                val s = (.35f + .65f * a) * (1f - .42f * aside)
                scaleX = s; scaleY = s
                alpha = (a * 1.6f).coerceIn(0f, 1f)
                translationY = tall.toPx() * ((1f - a) * .32f - .06f - .19f * aside)
            })
        }
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val low = maxHeight < 520.dp
            Text(status, Modifier.align(Alignment.BottomCenter).padding(bottom = if (low) 92.dp else 118.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium, color = Quiet)
            Column(Modifier.align(Alignment.BottomCenter).padding(start = 28.dp, end = 28.dp, bottom = if (low) 124.dp else 164.dp).widthIn(max = 520.dp)
                .heightIn(max = maxHeight * .38f), Arrangement.spacedBy(16.dp)) {
                val tint = Tint.named(state.tint)
                when {
                    problem != null -> LiveCard("Talk", problem, tint, Modifier) {
                        if (!granted) TextButton({ permission.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone", color = Color.White) }
                        else if (!ready) TextButton({ online = true }) { Text("Use it anyway", color = Color.White) }
                    }
                    answer.isNotBlank() -> {
                        Text(heard, style = MaterialTheme.typography.bodyLarge, color = Quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        LiveCard("NiteLM", answer, tint, Modifier) { if (silent) Text("No offline English voice is installed, so answers are only written.", color = Quiet) }
                    }
                    heard.isNotEmpty() -> LiveCard("You", heard, tint, Modifier) {}
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = if (low) 16.dp else 36.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                val round = Modifier.size(62.dp)
                LiveControl("Microphone", if (mic) NiteIcons.Mic else NiteIcons.MicOff, round, 26.dp,
                    if (mic) Color.White else Glass, if (mic) Color.Black else Color.White, enabled = ready, on = mic) { talk.switchMic() }
                LiveControl("Close Talk", NiteIcons.Close, round, 26.dp, Glass, Color.White, onClick = onClose)
            }
        }
    }
}
