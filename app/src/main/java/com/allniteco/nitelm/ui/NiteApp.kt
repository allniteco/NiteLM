@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.allniteco.nitelm.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import com.allniteco.nitelm.BuildConfig
import com.allniteco.nitelm.Quick
import com.allniteco.nitelm.R
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.Layout
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.allniteco.nitelm.core.*
import com.allniteco.nitelm.distribution.ModelArtifact
import com.allniteco.nitelm.distribution.ModelCatalog
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Backdrop blur behind the open drawer; the reference reduces the app to soft shapes. */
private val DrawerBackdropBlur = 32.dp

/** Finger travel from closed to open, measured on the reference (~170 dp). */
internal val DrawerTravel = 170.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NiteApp(
    state: UiState,
    vm: NiteViewModel,
    legacyLaunch: Boolean = false,
    launchReleased: Boolean = true,
) {
    var routeName by rememberSaveable { mutableStateOf(Destination.Chat.name) }
    var backStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var openModel by rememberSaveable { mutableStateOf(ModelCatalog.reference.toJson()) }
    val pickFile = rememberFilePicker(vm::attach)
    val pickPicture = rememberPicturePicker(vm::attach)
    val takePicture = rememberCamera(vm::attach)
    // The file being looked at.
    var looking by rememberSaveable { mutableStateOf<String?>(null) }
    var viewing by rememberSaveable(stateSaver = listSaver<SentFile?, String>({ it?.let { f -> listOf(f.id, f.name) }.orEmpty() }, { SentFile(it[0], it[1]) })) { mutableStateOf(null) }
    val storeSearch = remember { StoreSearch() }
    var modeSheet by rememberSaveable { mutableStateOf(false) }
    var skillSheet by rememberSaveable { mutableStateOf(false) }
    var toolsSheet by rememberSaveable { mutableStateOf(false) }
    var webDialog by rememberSaveable { mutableStateOf(false) }
    var deepDialog by rememberSaveable { mutableStateOf(false) }
    var webSearch by rememberSaveable { mutableStateOf(false) }
    /** Turning web search on also answers the last question again. */
    var askAgain by rememberSaveable { mutableStateOf(false) }
    // The first time, a person reads what is sent, and to whom, before anything is.
    fun toggleWeb() { if (!vm.toggleWeb()) webSearch = true }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchShown by rememberSaveable { mutableStateOf(false) }
    var searchPlace by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var live by rememberSaveable { mutableStateOf(false) }
    var talk by rememberSaveable { mutableStateOf(false) }
    /** The sent message being reworded. */
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val draft = rememberTextFieldState()
    // Where the cursor stands on the screen: Home's avatar follows it with its eyes.
    val caret = remember { mutableStateOf<Offset?>(null) }
    val composerHeight = remember { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    // Reference: switching tabs in the dock swaps the page instantly, with no slide.
    var tabSwitch by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun dismissComposer() {
        focusManager.clearFocus()
        keyboard?.hide()
    }
    val route = Destination.entries.firstOrNull { it.name == routeName } ?: Destination.Chat
    val conversation = route == Destination.Chat
    val motion = remember { SeekableTransitionState(route) }
    val transition = rememberTransition(motion, label = "Soft Slide")
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeTarget = WindowInsets.imeAnimationTarget
    val keyboardUp by remember(imeTarget, density) { derivedStateOf { imeTarget.getBottom(density) > 0 } }
    // The composer's position and its shape (two rows, margins, hint) both ride on the real keyboard, both ways:
    // a separate hide spring collapsed it to one row while the keyboard was still on screen.
    var keyboardHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(imeTarget, density) {
        snapshotFlow { imeTarget.getBottom(density) }.collect { if (it > 0) keyboardHeight = it }
    }
    val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    // 0 = keyboard down, 1 = fully up. Measured against the remembered keyboard height: the system resets its
    // animation source to 0 a frame before the hide lands, which made the last frame read as fully open.
    val reducedMotion = state.preferences.reducedMotion
    val keyboardProgress: () -> Float = remember(ime, density, reducedMotion) {
        {
            val current = ime.getBottom(density)
            val height = keyboardHeight
            if (reducedMotion || height == 0) { if (current > 0) 1f else 0f }
            else (current.toFloat() / height).coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(route, state.preferences.reducedMotion) {
        if (state.preferences.reducedMotion || tabSwitch) motion.snapTo(route) else motion.animateTo(route)
    }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    // 0 = closed, 1 = open. Follows the finger during a drag, as in the reference, then settles.
    val drawerProgress = remember { Animatable(if (drawerOpen) 1f else 0f) }
    val scope = rememberCoroutineScope()
    // velocity is in progress units per second, so a fling hands off to the settle without a hitch.
    fun settleDrawer(open: Boolean, velocity: Float = 0f) {
        drawerOpen = open
        val target = if (open) 1f else 0f
        scope.launch {
            if (state.preferences.reducedMotion) drawerProgress.snapTo(target)
            else drawerProgress.animateTo(target, spring(Spring.DampingRatioNoBouncy, 800f), velocity)
        }
    }
    fun closeDrawer() = settleDrawer(false)
    // The dock belongs to pages reached from the dock; Settings opened from the drawer has none, as in the reference.
    var dockTab by rememberSaveable { mutableStateOf(false) }
    // Going back finds a screen as it was left: scrolled, searched, filtered.
    val screens = rememberSaveableStateHolder()
    /** This screen, for the way back; a model's page also remembers whose it is. */
    fun here() = if (route == Destination.Details) "$routeName:$openModel" else routeName
    fun back() {
        tabSwitch = false
        dismissComposer()
        forward = false
        val previous = backStack.lastOrNull() ?: Destination.Chat.name
        routeName = previous.substringBefore(':')
        if (':' in previous) openModel = previous.substringAfter(':')
        backStack = ArrayList(backStack.dropLast(1))
    }
    fun go(destination: Destination) {
        // A link to the screen it came from, like "Back to Model Store", goes back.
        if (route != Destination.Chat && backStack.lastOrNull()?.substringBefore(':') == destination.name) { closeDrawer(); back(); return }
        tabSwitch = false
        closeDrawer()
        if (routeName != destination.name) {
            dismissComposer()
            forward = true
            screens.removeState(destination.name)
            backStack = ArrayList(backStack + here())
            routeName = destination.name
        }
    }
    fun switchHomeDestination(destination: Destination) {
        if (destination == route) return
        when {
            route == Destination.Chat -> { go(destination); dockTab = true }
            destination == Destination.Chat -> back()
            else -> go(destination)
        }
        tabSwitch = destination != Destination.Settings
    }
    fun openChat(id: String?) {
        val current = vm.state.value
        if (current.generating && current.activeId != id) {
            vm.notice("Stop generation before changing conversations.")
            return
        }
        if (id != current.activeId || id == null) {
            draft.clearText()
            editing = null
        }
        dismissComposer()
        vm.open(id)
        closeDrawer()
        tabSwitch = false
        forward = false
        // From a list, or from Plugins with a skill, back returns there. Only the way since the last chat is kept, or it would grow without end.
        backStack = if (route !in listOf(Destination.History, Destination.Projects, Destination.Plugins)) arrayListOf()
            else ArrayList(listOf(Destination.Chat.name) + backStack.takeLastWhile { it != Destination.Chat.name } + here())
        routeName = Destination.Chat.name
    }
    // Reference: a chat started by pulling up opens with the keyboard ready.
    val composerFocus = remember { FocusRequester() }
    fun startTyping() {
        scope.launch {
            withFrameNanos { }
            runCatching { composerFocus.requestFocus() }
            keyboard?.show()
        }
    }
    fun startNewChat() { openChat(null); startTyping() }
    fun toggleDeep() { if (state.deep || vm.deepExplained) vm.setDeep(!state.deep) else deepDialog = true }
    val dictate = rememberDictation(vm::notice) { said ->
        draft.edit { append(if (length == 0 || charAt(length - 1).isWhitespace()) said else " $said") }
    }
    fun manage(id: String) {
        if (vm.state.value.generating && vm.state.value.activeId != id) {
            vm.notice("Stop generation before changing conversations.")
            return
        }
        openChat(id)
        forward = true
        routeName = Destination.Branches.name
        if (backStack.isEmpty()) backStack = arrayListOf(Destination.Chat.name)
    }
    BackHandler(drawerOpen) { closeDrawer() }
    PredictiveBackHandler(!drawerOpen &&!imeVisible && (route != Destination.Chat || backStack.isNotEmpty())) { gesture ->
        val previous = Destination.entries.firstOrNull { it.name == backStack.lastOrNull()?.substringBefore(':') } ?: Destination.Chat
        forward = false
        tabSwitch = false
        try {
            gesture.collect { event ->
                if (!state.preferences.reducedMotion) motion.seekTo(event.progress, previous)
            }
            back()
        } catch (cancelled: CancellationException) {
            if (!state.preferences.reducedMotion) {
                scope.launch {
                    if (routeName == route.name) motion.animateTo(route)
                }
            }
            throw cancelled
        }
    }
    val shared by vm.shared.collectAsStateWithLifecycle()
    LaunchedEffect(shared) {
        shared?.let {
            draft.setTextAndPlaceCursorAtEnd(it)
            vm.sharedTaken()
            routeName = Destination.Chat.name
            backStack = arrayListOf()
        }
    }
    val quick by vm.quick.collectAsStateWithLifecycle()
    LaunchedEffect(quick, state.ready, launchReleased) {
        val wanted = quick ?: return@LaunchedEffect
        if (!state.ready || !launchReleased) return@LaunchedEffect
        vm.quick.value = null
        if (vm.state.value.generating && vm.state.value.activeId != null) { vm.notice("Stop generation before starting a new chat."); return@LaunchedEffect }
        live = false
        talk = false
        searching = false
        viewing = null
        looking = null
        // On an empty chat already: what is half written there stays.
        if (vm.state.value.active?.messages.isNullOrEmpty()) { closeDrawer(); routeName = Destination.Chat.name; backStack = arrayListOf() } else openChat(null)
        when (wanted) {
            Quick.Ask -> startTyping()
            Quick.Deep -> when {
                vm.state.value.models.isEmpty() -> vm.notice("Deep search needs a model. Get one from Models first.")
                vm.deepExplained -> { vm.setDeep(true); startTyping() }
                else -> deepDialog = true
            }
            Quick.Talk -> { dismissComposer(); vm.reader.stop(); talk = true }
        }
    }
    // Opened from the widget over a keyboard that was left up, it would come back over Talk, which has nothing to type in.
    LaunchedEffect(talk, imeVisible) { if (talk && imeVisible) dismissComposer() }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        state.notice?.let { notice ->
            snack.showSnackbar(notice)
            if (vm.state.value.notice == notice) vm.notice(null)
        }
    }

    NiteTheme(state.preferences, Tint.named(state.tint)) {
        val colors = MaterialTheme.colorScheme
        val emptyChat = state.ready && state.active?.messages.isNullOrEmpty()
        val showEmptyHome = emptyChat && route == Destination.Chat
        val temporary = state.active?.temporary ?: state.temporary
        val ghost = remember { TemporaryMotion(temporary) }
        LaunchedEffect(temporary, emptyChat) {
            val target = if (temporary && emptyChat) 1f else 0f
            // Only the button plays it: sending the first message, or opening another chat, changes the whole screen.
            if (!emptyChat || state.preferences.reducedMotion) ghost.progress.snapTo(target) else ghost.progress.animateTo(target, ChromeSpring)
        }
        val dashes = animateFloatAsState(if (temporary) 1f else 0f, when {
            state.preferences.reducedMotion -> snap()
            temporary -> tween(270, delayMillis = 140, easing = FastOutLinearInEasing)
            else -> tween(220, easing = LinearOutSlowInEasing)
        }, label = "dashes")
        val files by vm.library.state.collectAsStateWithLifecycle()
        val waiting = files.waitingFor(state.active)
        // Reference: the tab bar belongs to the home and store tabs only; Settings covers it.
        val showDock = showEmptyHome || (emptyChat && dockTab && route == Destination.Models &&
            backStack.lastOrNull() == Destination.Chat.name)
        val dockBottom = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom)
        val safeBottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        val safeSides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        val composerBottom = if (showEmptyHome) {
            safeBottom.union(dockBottom.add(WindowInsets(bottom = HomeDockClearance)))
        } else safeBottom
        val canBlur = rememberBackdropBlur()
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val dark = LocalDarkAppearance.current
        // Reference: the app behind is fully blurred after the first ~30 dp of drag; the drawer content follows later.
        val reduced = state.preferences.reducedMotion
        // One transition for every page change, as in the reference (shared axis, fade through): the old page
        // fades out drifting 20 dp, the new one fades in from 40 dp, mirrored on back. Header and page share it.
        val pageTransition: AnimatedContentTransitionScope<Destination>.() -> ContentTransform = {
            if (reduced || tabSwitch) (EnterTransition.None togetherWith ExitTransition.None using null) else {
                val direction = if (forward) 1 else -1
                val slide = tween<IntOffset>(220, easing = FastOutSlowInEasing)
                slideInHorizontally(slide) { direction * with(density) { 40.dp.roundToPx() } } +
                    fadeIn(tween(150, delayMillis = 60, easing = LinearOutSlowInEasing)) togetherWith
                    slideOutHorizontally(slide) { -direction * with(density) { 20.dp.roundToPx() } } +
                    fadeOut(tween(70, easing = FastOutLinearInEasing)) using
                    // No size animation: it grew the page out of the top-left corner when the dock or insets changed.
                    null
            }
        }
        // Composer and dock fade with the same timing when a page change shows or hides them.
        val chromeEnter = if (reduced || tabSwitch) EnterTransition.None else fadeIn(tween(150, delayMillis = 60, easing = LinearOutSlowInEasing))
        val chromeExit = if (reduced || tabSwitch) ExitTransition.None else fadeOut(tween(70, easing = FastOutLinearInEasing))
        val drawerShown by remember { derivedStateOf { drawerProgress.value > 0f } }
        fun backdropProgress() = (drawerProgress.value / .2f).coerceIn(0f, 1f)
        val drawerGestures = (route == Destination.Chat || drawerOpen) && (!imeVisible || drawerOpen)
        val headerInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        val headerHeight = headerInsets.asPaddingValues().calculateTopPadding() + NiteChrome.headerHeight
        val homePadding = remember(headerHeight, density) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
                override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
                override fun calculateTopPadding() = headerHeight
                override fun calculateBottomPadding() = with(density) { composerHeight.intValue.toDp() } + 8.dp
            }
        }
        Box(Modifier.fillMaxSize().background(colors.background)
            .then(if (!drawerGestures) Modifier else Modifier.pointerInput(rtl) {
                val travel = DrawerTravel.toPx()
                val fling = 400.dp.toPx()
                val tracker = VelocityTracker()
                var progress = 0f
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking(); progress = drawerProgress.value },
                    onDragEnd = {
                        val velocity = tracker.calculateVelocity().x * (if (rtl) -1 else 1)
                        settleDrawer(if (abs(velocity) > fling) velocity > 0 else progress > .5f, velocity / travel)
                    },
                    onDragCancel = { settleDrawer(progress > .5f) },
                ) { change, amount ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    progress = (progress + (if (rtl) -amount else amount) / travel).coerceIn(0f, 1f)
                    scope.launch { drawerProgress.snapTo(progress) }
                }
            })) {
                Box(Modifier.fillMaxSize()
                    .graphicsLayer {
                        val radius = DrawerBackdropBlur.toPx() * backdropProgress()
                        renderEffect = if (canBlur && radius > .5f) BlurEffect(radius, radius, TileMode.Clamp) else null
                    }
                    .then(if (drawerOpen || live || talk || viewing != null || looking != null || searchShown) Modifier.clearAndSetSemantics { } else Modifier)) {
                    // Reference: a tab page scrolls on under the tab bar, which fades it out; it is never cut off in a line.
                    val dockedPage = showDock && !showEmptyHome && !imeVisible
                    val pageBottom = if (dockedPage) dockBottom.asPaddingValues().calculateBottomPadding() + HomeDockClearance else 0.dp
                    Box(
                        Modifier.fillMaxSize()
                            .windowInsetsPadding(if (showEmptyHome || dockedPage) safeSides else safeSides.union(safeBottom)),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        transition.AnimatedContent(
                            modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().clipToBounds(),
                            transitionSpec = pageTransition,
                        ) { screen ->
                            Box(Modifier.fillMaxSize()) {
                                CompositionLocalProvider(LocalPageTopPadding provides headerHeight, LocalPageBottomPadding provides pageBottom) {
                                    if (!state.ready) {
                                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                                    } else when (screen) {
                                        Destination.Chat -> {
                                            if (emptyChat) {
                                                // Reference: a file that waits takes the greeting's place, with ideas for it above the box.
                                                if (launchReleased && waiting.isEmpty()) {
                                                    // Reference: the greeting stays while typing, re-centred above the composer.
                                                    EmptyHome(
                                                        state,
                                                        Modifier.fillMaxSize().windowInsetsPadding(composerBottom)
                                                            .padding(homePadding),
                                                        onMode = { modeSheet = true },
                                                        go = ::go,
                                                        onDeepSearch = { toggleDeep(); if (vm.state.value.deep) startTyping() },
                                                        motion = ghost,
                                                        typing = keyboardUp,
                                                        caret = { caret.value },
                                                    )
                                                }
                                            } else {
                                                ChatScreen(state, vm, composerHeight, { modeSheet = true }, ::go, draft::setTextAndPlaceCursorAtEnd,
                                                    onLookUp = { if (vm.webExplained) { vm.setWeb(true); vm.regenerate() } else { askAgain = true; webSearch = true } },
                                                    onNewChat = ::startNewChat,
                                                    openFile = { viewing = it }, openMade = { looking = it }, picture = vm.library::picture,
                                                    onEdit = { message ->
                                                        editing = message.id
                                                        draft.setTextAndPlaceCursorAtEnd(message.text)
                                                        runCatching { composerFocus.requestFocus() }
                                                        keyboard?.show()
                                                    })
                                            }
                                        }
                                        else -> screens.SaveableStateProvider(screen.name) { when (screen) {
                                        Destination.History, Destination.Projects ->
                                            HistoryScreen(state, vm.library, ::openChat, { go(Destination.Projects) },
                                                screen == Destination.Projects, ::manage)
                                        Destination.Branches -> ManageScreen(state, vm, ::openChat)
                                        Destination.Models -> ModelsScreen(state, vm, storeSearch, { openModel = it.toJson(); go(Destination.Details) }, ::go)
                                        Destination.Details -> ModelDetails(
                                            remember(openModel) { (ModelArtifact.fromJson(openModel) ?: ModelCatalog.reference)
                                                .let { open -> ModelCatalog.artifacts.firstOrNull { it.sha256 == open.sha256 } ?: open } }, storeSearch, state, vm, { openModel = it.toJson() }, ::go)
                                        Destination.Intelligence -> IntelligenceScreen(state, vm, ::go)
                                        Destination.Installed, Destination.Downloads, Destination.Recommend, Destination.Hardware,
                                        Destination.Configuration, Destination.Benchmarks, Destination.Import ->
                                            ModelUtility(screen, state, vm, ::go)
                                        Destination.Plugins -> PluginsScreen(state, vm, { webSearch = true }) { openChat(null); vm.setSkill(it) }
                                        Destination.Settings, Destination.Personalization, Destination.Appearance, Destination.Accessibility, Destination.Privacy,
                                        Destination.Storage, Destination.About -> SettingsScreen(screen, state, vm, ::go)
                                            Destination.Chat -> Unit
                                        } }
                                    }
                                }
                            }
                        }
                    }
                    val activeChat = state.active
                    val canManage = conversation && activeChat != null && !showEmptyHome
                    // Reference: content scrolls under the floating header and fades linearly into the background
                    // from the top of the screen to the header's bottom edge (no frosted glass).
                    if (!showEmptyHome) Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(headerHeight + 24.dp)
                            .background(Brush.verticalGradient(0f to colors.background, .7f to colors.background.copy(alpha = .94f), 1f to Color.Transparent)),
                    )
                    // The header belongs to the page in the reference, so it moves with the same transition.
                    transition.AnimatedContent(Modifier.fillMaxWidth().align(Alignment.TopCenter), transitionSpec = pageTransition) { route ->
                        Row(
                            Modifier.fillMaxWidth().launchReveal()
                                .windowInsetsPadding(headerInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                .padding(horizontal = NiteChrome.headerGutter).heightIn(min = NiteChrome.headerHeight),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val actionWidth = if (route == Destination.Chat && showEmptyHome) NiteChrome.chromeVisual * 2 + HomeActionsGap
                                else if (route == Destination.Chat && canManage) NiteChrome.chromeVisual * 2 else NiteChrome.actionTarget
                            Box(Modifier.width(actionWidth)) {
                                if (route == Destination.Chat) {
                                    ChromeAction(NiteIcons.Menu, "Open navigation", {
                                        dismissComposer()
                                        settleDrawer(true)
                                    })
                                } else {
                                    ChromeAction(NiteIcons.ArrowBack, "Back", ::back)
                                }
                            }
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                // Chat shows no title, like the reference; the drawer lists the conversation.
                                if (route != Destination.Chat) Text(
                                    route.label,
                                    Modifier.semantics { heading() }.padding(horizontal = 4.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(Modifier.width(actionWidth), horizontalArrangement = Arrangement.End) {
                                if (route == Destination.Chat && showEmptyHome) {
                                    HomeActions(ghost, temporary, { dismissComposer(); searchShown = true; searching = true }, { searchPlace = it }) {
                                        vm.state.value.let { now -> vm.setTemporary(!(now.active?.temporary ?: now.temporary)) }
                                    }
                                } else if (route == Destination.Chat) ChromeGroup {
                                    ChromeGroupAction(NiteIcons.Edit, "New conversation", { openChat(null) }, !state.generating)
                                    if (canManage) {
                                        var chatMenu by remember { mutableStateOf(false) }
                                        Box {
                                            ChromeGroupAction(NiteIcons.MoreVert, "Conversation options", { chatMenu = true })
                                            state.active?.let { chat ->
                                                ChatMenu(chat, chatMenu, { chatMenu = false }, vm, state.generating,
                                                    onNewChat = { openChat(null) }, onBranches = { go(Destination.Branches) })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    AnimatedVisibility(conversation, Modifier.align(Alignment.BottomCenter), chromeEnter, chromeExit) {
                        val margins = rememberComposerPadding(keyboardProgress, collapsed = NiteChrome.composerMargin, expanded = NiteChrome.composerFocusedMargin)
                        Box(
                            Modifier.fillMaxWidth().launchReveal()
                                // Reference: messages fade into the background over 40 dp from the composer's top edge.
                                .then(if (showEmptyHome) Modifier else Modifier.drawBehind {
                                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, colors.background), endY = 40.dp.toPx()))
                                })
                                .windowInsetsPadding(composerBottom.union(safeSides))
                                .padding(margins),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(Modifier.widthIn(max = NiteChrome.composerMaxWidth).fillMaxWidth()
                                .onSizeChanged { composerHeight.intValue = it.height }) {
                                if (state.saveFailed) RowItem("Changes are unsaved", "Free storage and retry.", NiteIcons.Storage,
                                    trailing = { TextButton(vm::retrySave) { Text("Retry save") } })
                                if (state.storageError) RowItem("Saved data is unreadable", "The original file was preserved.", NiteIcons.Storage,
                                    trailing = { TextButton(vm::retryRead) { Text("Reload") } })
                                SlashPrompts(vm.library, draft)
                                // Reference: ideas for the file, until something is typed.
                                val untyped by remember(draft) { derivedStateOf { draft.text.isEmpty() } }
                                if (emptyChat && untyped && !keyboardUp && waiting.isNotEmpty()) FileStarters(if (waiting.all { it.picture }) pictureStarters else fileStarters) { draft.setTextAndPlaceCursorAtEnd(it) }
                                val skill = files.skill(state.skill)
                                if (emptyChat && untyped && !keyboardUp && waiting.isEmpty() && skill != null) FileStarters(skill.starters.map { SavedPrompt(it, it) }) { draft.setTextAndPlaceCursorAtEnd(it) }
                                val pictureWaits = editing == null && waiting.any { it.picture }
                                if (pictureWaits) PictureHelp(state, vm) { go(Destination.Models) }
                                if (editing != null) ComposerChip(NiteIcons.Edit, "Editing your message", "Cancel editing") { editing = null; draft.clearText() }
                                else if (skill != null || state.deep) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (state.deep) ComposerChip(NiteIcons.Search, "Deep search", "Turn off deep search") { vm.setDeep(false) }
                                    if (skill != null) ComposerChip(NiteIcons.Lightbulb, skill.name, "Turn off ${skill.name}") { vm.setSkill(null) }
                                }
                                Composer(
                                    draft, { caret.value = it }, state.generating, {
                                        dismissComposer()
                                        toolsSheet = true
                                    },
                                    {
                                        if (state.generating) vm.stop()
                                        else if (vm.send(draft.text.toString(), edits = editing)) { draft.clearText(); editing = null }
                                    },
                                    // Nothing goes until the file is read, so it is never left behind.
                                    // Nor does a picture the model cannot see: the answer would be made up.
                                    state.canSend && files.reading == null && (!pictureWaits || (state.model?.sha256 ?: state.rememberedModel) in state.seeing), if (editing == null) waiting else emptyList(), files.reading, vm.library::picture,
                                    { viewing = it }, { vm.library.remove(it.id) },
                                    keyboardProgress,
                                    composerFocus,
                                    effortLabel(state),
                                    { modeSheet = true },
                                    state.web, ::toggleWeb, files.documents.any { state.activeId in it.chats },
                                    // shortcut: Talk is debug-only until the release may ask for the microphone (privacy page, Data safety).
                                    if (BuildConfig.DEBUG) ({ dismissComposer(); vm.reader.stop(); talk = true }) else null,
                                    dictate,
                                    dashes::value,
                                )
                            }
                        }
                    }
                    // Reference: the dock is back in place as soon as the keyboard starts hiding, under the sliding keyboard.
                    AnimatedVisibility(showDock && !keyboardUp, Modifier.align(Alignment.BottomCenter), chromeEnter, chromeExit) {
                        // Solid behind the bar, with a soft fade above it, so pages never show through or end in a hard edge.
                        val fade = if (showEmptyHome) 0.dp else 28.dp
                        Box(Modifier.fillMaxWidth().launchReveal().drawBehind {
                            val top = fade.toPx()
                            if (top > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, colors.background), endY = top),
                                size = size.copy(height = top))
                            drawRect(colors.background, Offset(0f, top))
                        }.padding(top = fade), contentAlignment = Alignment.Center) {
                            HomeDock(route, ::switchHomeDestination, Modifier.windowInsetsPadding(dockBottom.union(safeSides)))
                        }
                    }
                    if (showEmptyHome) GhostFlight(ghost)
                    SnackbarHost(
                        snack,
                        Modifier.align(Alignment.BottomCenter)
                            .windowInsetsPadding((if (conversation) composerBottom else safeBottom).union(safeSides))
                            .offset { IntOffset(0, -(if (conversation) composerHeight.intValue else 0) - 8.dp.roundToPx()) },
                    )
                }
            if (modeSheet) ModelPicker(
                state,
                onEffort = { effort ->
                    vm.preferences { it.copy(mode = if (effort == Effort.Fast) Mode.Lite else Mode.Adaptive) }
                    if (effort != Effort.Fast) vm.setThinking(effort == Effort.Think)
                },
                onModel = vm::activate,
                onDismiss = { modeSheet = false },
            )
            if (drawerShown || drawerOpen) {
                Box(Modifier.fillMaxSize().drawBehind {
                    val p = backdropProgress()
                    // Chat titles cross the whole screen, so even the blurred face has to stay well behind them.
                    drawRect(colors.background.copy(alpha = (if (canBlur) .6f else .94f) * p))
                    // Measured on the reference: a light wash on the drawer side, fading across the screen.
                    val wash = if (dark) Color.White else Color.Black
                    val stops = (if (dark) listOf(.15f, .08f, .05f) else listOf(.10f, .04f, 0f)).map { wash.copy(alpha = it * p) }
                    drawRect(Brush.horizontalGradient(if (rtl) stops.reversed() else stops))
                })
                ConversationDrawer(state, drawerOpen, { drawerProgress.value }, ::openChat,
                    { dockTab = false; go(it) }, vm, ::manage, ::closeDrawer)
            }
            if (live) Box(Modifier.fillMaxSize().zIndex(2f)) { LiveScreen(state, vm) { live = false } }
            if (talk) Box(Modifier.fillMaxSize().zIndex(2f)) { TalkScreen(state, vm) { talk = false } }
            if (searchShown) Box(Modifier.fillMaxSize().zIndex(2f)) {
                ChatSearch(state.conversations, searchPlace, searching, state.preferences.reducedMotion, { openChat(it); searching = false }, { searching = false }) { searchShown = false }
            }
            looking?.let { id -> state.active?.messages?.firstOrNull { it.id == id } }?.let { Box(Modifier.fillMaxSize().zIndex(2f)) { MadeFileViewer(it, vm::notice) { looking = null } } }
            viewing?.let { Box(Modifier.fillMaxSize().zIndex(2f)) { FileViewer(it, vm.library) { viewing = null } } }
            LocalLaunchHandoff.current?.let { Box(Modifier.zIndex(3f)) { LaunchTitle(it) } }
            if (legacyLaunch) {
                AnimatedVisibility(
                    visible = !state.ready,
                    modifier = Modifier.zIndex(1f),
                    enter = EnterTransition.None,
                    exit = if (state.preferences.reducedMotion) ExitTransition.None else fadeOut(tween(300)),
                ) {
                    Box(Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
                        Image(
                            painterResource(if (LocalDarkAppearance.current) R.drawable.launch_mark_dark else R.drawable.launch_mark),
                            contentDescription = null,
                            modifier = Modifier.size(288.dp),
                        )
                    }
                }
            }
        }
        if (webSearch) WebSearchDialog({ webSearch = false; askAgain = false }) { webSearch = false; vm.setWeb(true); if (askAgain) { askAgain = false; vm.regenerate() } }
        if (deepDialog) DeepSearchDialog({ deepDialog = false }) { deepDialog = false; vm.setDeep(true); startTyping() }
        if (webDialog) WebDialog({ webDialog = false }) { webDialog = false; vm.attachFromWeb(it) }
        if (skillSheet) SkillSheet(files, state.skill, { skillSheet = false }, { skillSheet = false; go(Destination.Plugins) }) { skillSheet = false; vm.setSkill(it) }
        if (toolsSheet) NiteSheet({ toolsSheet = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Heading("Chat tools")
                RowItem("Add a picture", "Ask about a photo, a screenshot or a page", NiteIcons.Photo,
                    onClick = { toolsSheet = false; pickPicture() })
                if (takePicture != null) RowItem("Take a picture", "With this phone's camera", NiteIcons.CameraAlt,
                    onClick = { toolsSheet = false; takePicture() })
                RowItem("Add a file", "PDF, Word, Excel, PowerPoint or text. It stays on this phone.", NiteIcons.AttachFile,
                    onClick = { toolsSheet = false; pickFile() })
                RowItem("Skills", files.skill(state.skill)?.let { "${it.name} is on" } ?: "Study helper, Email writer, or your own", NiteIcons.Lightbulb,
                    onClick = { toolsSheet = false; skillSheet = true })
                RowItem("Web search", "Look questions up before answering, with links to the pages", NiteIcons.Language,
                    trailing = { Switch(state.web, null) }, onClick = { toolsSheet = false; toggleWeb() })
                RowItem("Deep search", "Several searches and whole pages for your next question. Takes a minute or more.", NiteIcons.Search,
                    trailing = { Switch(state.deep, null) }, onClick = { toolsSheet = false; toggleDeep() })
                if (showEmptyHome) {
                    Section(stringResource(R.string.home_prompt_starters))
                    PromptStarters { prompt ->
                        toolsSheet = false
                        draft.setTextAndPlaceCursorAtEnd(prompt)
                    }
                }
                RowItem("Add from the web", "Keep one page you name, or a Wikipedia article, with this chat", NiteIcons.Description,
                    onClick = { toolsSheet = false; webDialog = true })
                RowItem("Saved prompts", "Or type / in the message field", NiteIcons.Bolt,
                    onClick = { toolsSheet = false; draft.setTextAndPlaceCursorAtEnd("/") })
                // shortcut: NiteLM Live is debug-only until its voice models ship through the model store.
                if (BuildConfig.DEBUG) RowItem("NiteLM Live", "Experiment: hands-free conversation, slower than Talk", NiteIcons.Voice,
                    onClick = { toolsSheet = false; dismissComposer(); vm.reader.stop(); live = true })
                RowItem("Import a GGUF model", "Install a model from local storage", NiteIcons.FileOpen,
                    onClick = { toolsSheet = false; go(Destination.Import) })
                RowItem("Choose an intelligence mode", icon = NiteIcons.Tune,
                    onClick = { toolsSheet = false; modeSheet = true })
                RowItem("Manage local models", icon = NiteIcons.Memory,
                    onClick = { toolsSheet = false; go(Destination.Installed) })
            }
        }
    }
}

fun modeIcon(mode: Mode): ImageVector = if (mode == Mode.Lite) NiteIcons.Bolt else NiteIcons.Tune
// Padding is read during measurement, so IME frames don't recompose the composer.
@Composable
private fun rememberComposerPadding(
    progress: () -> Float,
    collapsed: Dp,
    expanded: Dp,
    expandedBottom: Dp = 0.dp,
): PaddingValues {
    return remember(progress, collapsed, expanded, expandedBottom) {
        object : PaddingValues {
            private fun horizontal() = collapsed + (expanded - collapsed) * progress()
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = horizontal()
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = horizontal()
            override fun calculateTopPadding() = 0.dp
            override fun calculateBottomPadding() = if (expandedBottom == 0.dp) 0.dp else expandedBottom * progress()
        }
    }
}

/** Says above the message box what the next message is part of, with a way out of it. */
@Composable
private fun ComposerChip(icon: ImageVector, text: String, close: String, onClose: () -> Unit) = Row(
    Modifier.padding(bottom = 8.dp).clip(NiteChrome.capsule).background(selectedChrome()).padding(start = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(18.dp))
    Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
    ActionIcon(NiteIcons.Close, close, onClose)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Composer(
    draft: TextFieldState,
    onCaret: (Offset?) -> Unit,
    generating: Boolean,
    onTools: () -> Unit,
    onSend: () -> Unit,
    ready: Boolean,
    files: List<Document>,
    reading: String?,
    picture: (String) -> java.io.File?,
    openFile: (SentFile) -> Unit,
    removeFile: (Document) -> Unit,
    keyboardProgress: () -> Float,
    focusRequester: FocusRequester,
    effort: AnnotatedString,
    onEffort: () -> Unit,
    web: Boolean,
    onWeb: () -> Unit,
    withFiles: Boolean,
    onTalk: (() -> Unit)? = null,
    onDictate: () -> Unit,
    dashed: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor = colors.onSurface
    val surface = chromeSurface()
    val filesWaiting = files.isNotEmpty()
    // Reference: with a file in it the box stands open, whether or not the keyboard is up.
    val opened = animateFloatAsState(if (filesWaiting || reading != null) 1f else 0f, if (LocalReducedMotion.current) snap() else tween(220), label = "files")
    val keyboard = keyboardProgress
    @Suppress("NAME_SHADOWING") val keyboardProgress = remember(keyboard) { { maxOf(keyboard(), opened.value) } }
    // Reference: as the keyboard rises the field moves above a tools row, so the composer grows to two rows.
    val inputPadding = rememberComposerPadding(keyboardProgress, collapsed = 56.dp, expanded = 14.dp, expandedBottom = 48.dp)
    val empty by remember(draft) { derivedStateOf { draft.text.isEmpty() } }
    val typed by remember(draft) { derivedStateOf { draft.text.isNotBlank() } }
    val canSend = typed || filesWaiting
    val scroll = rememberScrollState()
    var textLayout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    var textPlace by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(draft) {
        snapshotFlow {
            val at = draft.selection.end
            textLayout?.invoke()?.takeIf { at <= it.layoutInput.text.length }
                ?.let { textPlace + it.getCursorRect(at).center - Offset(0f, scroll.value.toFloat()) }
        }.collect { onCaret(it) }
    }
    // Voice typing stands beside another button when there is one: Talk, or Send for files that wait.
    val beside = onTalk != null || filesWaiting
    val shape = NiteChrome.composerShape
    // Reference: closing the keyboard also drops focus, so no cursor is left beside the re-centred hint.
    // Read at placement, so the hint glides from start (keyboard up) to centre (down) without recomposing.
    // Reference: focus is dropped only after the keyboard is fully down; clearing it mid-slide sends a second
    // hide that restarts the system animation and lets the keyboard cover the composer. The cursor is hidden
    // from the first frame instead, so it never sits apart from the gliding hint.
    val focusManager = LocalFocusManager.current
    val imeTarget = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    val keyboardUp by remember(imeTarget, density) { derivedStateOf { imeTarget.getBottom(density) > 0 } }
    val imeShown = WindowInsets.isImeVisible
    val chipVisible by remember { derivedStateOf { keyboardProgress() > .01f } }
    val chipBlur = rememberBackdropBlur()
    // Reference: leaving for recents (or another app) hides the keyboard while the app is still in front, so a
    // hidden keyboard alone does not mean the person dismissed it. Focus is dropped only if the window still has
    // focus a moment later; otherwise the field keeps it and the keyboard comes back on return, where it was.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    var focused by remember { mutableStateOf(false) }
    var restoreKeyboard by rememberSaveable { mutableStateOf(false) }
    // A keyboard that is slow to come up has not been dismissed.
    var keyboardCame by remember { mutableStateOf(false) }
    val softKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(imeShown, windowFocused) {
        when {
            !windowFocused -> if (focused) restoreKeyboard = true
            imeShown -> { restoreKeyboard = false; keyboardCame = true }
            restoreKeyboard -> {
                restoreKeyboard = false
                runCatching { focusRequester.requestFocus() }
                softKeyboard?.show()
            }
            focused && keyboardCame -> {
                delay(300)
                keyboardCame = false
                focusManager.clearFocus()
            }
            else -> keyboardCame = false
        }
    }
    Surface(
        modifier = Modifier.testTag("floating-composer").clip(shape).temporaryOutline(shape, colors.outlineVariant, colors.onSurfaceVariant, dashed),
        shape = shape,
        color = surface,
    ) {
        Column {
        if (filesWaiting || reading != null) WaitingFiles(files, reading, picture, openFile, removeFile)
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            BasicTextField(
                state = draft,
                modifier = Modifier.fillMaxWidth().padding(inputPadding).focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = contentColor),
                cursorBrush = SolidColor(if (imeShown && !keyboardUp) Color.Transparent else colors.primary),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                onTextLayout = { textLayout = it },
                scrollState = scroll,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                decorator = { field ->
                    // Reference: the hint is centred while the keyboard is down and slides, with the cursor beside its
                    // "A", to the start as the composer grows: one motion on the keyboard's own progress, both ways.
                    Layout(
                        content = {
                            if (empty) Text(if (web && !withFiles) "Ask with web search" else "Ask NiteLM", maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                            Box(Modifier.onGloballyPositioned { textPlace = it.positionInRoot() }, propagateMinConstraints = true) { field() }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 10.dp),
                    ) { measurables, constraints ->
                        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
                        val width = constraints.maxWidth
                        val height = maxOf(constraints.minHeight, placeables.maxOf { it.height })
                        layout(width, height) {
                            val hint = if (empty) placeables.first().width else 0
                            val shift = if (empty) ((width - hint) / 2f * (1f - keyboardProgress())).roundToInt() else 0
                            placeables.forEach { it.place(shift, (height - it.height) / 2) }
                        }
                    }
                },
            )
            ActionIcon(
                NiteIcons.Add, "Chat tools", onTools,
                modifier = Modifier.align(Alignment.BottomStart),
            )
            // Reference: the model and its effort appear beside "+" as the composer opens, fading in from a blur.
            // Composed only while it can be seen: even transparent, it would sit over the field and take its taps.
            if (chipVisible) Row(
                Modifier.align(Alignment.BottomStart).padding(start = NiteChrome.actionTarget + 4.dp, end = if (beside && !generating && !typed) 100.dp else 52.dp)
                    .graphicsLayer {
                        val p = keyboardProgress()
                        alpha = p
                        val blur = (1f - p) * 8.dp.toPx()
                        renderEffect = if (blur > .5f && chipBlur) BlurEffect(blur, blur, TileMode.Decal) else null
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    effort,
                    Modifier.weight(1f, fill = false).heightIn(min = NiteChrome.actionTarget).wrapContentHeight()
                        .clip(CircleShape).clickable(onClickLabel = "Change model or answer style", onClick = onEffort)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                IconToggleButton(web, { onWeb() }, Modifier.size(NiteChrome.actionTarget)) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (web) colors.primary else Color.Transparent), contentAlignment = Alignment.Center) {
                        Icon(NiteIcons.Language, "Web search", Modifier.size(20.dp), tint = if (web) colors.onPrimary else colors.onSurfaceVariant)
                    }
                }
            }
            // Voice typing takes the send button's place while nothing is typed, or stands beside Talk once there is room.
            if (!generating && !typed && (!beside || chipVisible)) ActionIcon(
                NiteIcons.Mic, "Voice typing", onDictate,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = if (beside) 48.dp else 0.dp)
                    .graphicsLayer { if (beside) alpha = keyboardProgress() },
            )
            // Reference: with nothing typed, the send button's place starts a voice conversation.
            if (!generating && !canSend && onTalk != null) FilledIconButton(
                onClick = onTalk,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(36.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
            ) { Icon(NiteIcons.Voice, "Start Talk", Modifier.size(22.dp)) }
            if (generating || canSend) FilledIconButton(
                onClick = onSend,
                enabled = generating || ready,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(36.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primary, contentColor = colors.onPrimary,
                ),
            ) {
                Icon(
                    if (generating) NiteIcons.Stop else NiteIcons.Send,
                    if (generating) "Stop generation" else "Send",
                    Modifier.size(22.dp),
                )
            }
        }
        }
    }
}
@Composable
private fun PromptStarters(setDraft: (String) -> Unit) {
    Panel(tiles = true) {
        RowItem("Plan something", icon = NiteIcons.Checklist, onClick = { setDraft("Help me plan ") })
        HorizontalDivider()
        RowItem("Explain a topic", icon = NiteIcons.Lightbulb, onClick = { setDraft("Explain ") })
        HorizontalDivider()
        RowItem("Draft an idea", icon = NiteIcons.Edit, onClick = { setDraft("Help me write ") })
    }
}

@Composable
private fun ChatScreen(
    state: UiState,
    vm: NiteViewModel,
    composerHeight: IntState,
    onMode: () -> Unit,
    go: (Destination) -> Unit,
    setDraft: (String) -> Unit,
    onLookUp: () -> Unit,
    onEdit: (Message) -> Unit,
    openFile: (SentFile) -> Unit,
    openMade: (String) -> Unit,
    picture: (String) -> java.io.File?,
    onNewChat: (() -> Unit)? = null,
) {
    val topPadding = LocalPageTopPadding.current
    val density = LocalDensity.current
    val messagePadding = remember(topPadding, density, composerHeight) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 16.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 16.dp
            override fun calculateTopPadding() = topPadding + 8.dp
            override fun calculateBottomPadding() = with(density) {
                composerHeight.intValue.toDp().coerceAtLeast(56.dp) + 12.dp
            }
        }
    }
    val conversation = state.active
    // The answer being written, or the last one written: it finishes fading in as a message of the chat.
    var writtenId by remember { mutableStateOf<String?>(null) }
    if (state.streamingId != null && state.streamingId != writtenId) writtenId = state.streamingId
    val written = remember(writtenId) { mutableMapOf<Int, Writing>() }
    val fades = !LocalReducedMotion.current
    val visibleMessages = remember(conversation?.messages, state.streamingId) {
        conversation?.messages.orEmpty().filterNot { it.id == state.streamingId }
    }
    val colors = MaterialTheme.colorScheme
    val reading by vm.reader.reading.collectAsStateWithLifecycle()
    val files by vm.library.state.collectAsStateWithLifecycle()
    // Each answer's measured stages and reasoning: live while it is produced, then folded above it.
    val traces = vm.traces
    val list = key(conversation?.id) { rememberLazyListState() }
    val scope = rememberCoroutineScope()
    var followTail by remember(conversation?.id) { mutableStateOf(true) }
    val lastIndex by remember(list) { derivedStateOf { (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0) } }
    val canJump by remember(list) { derivedStateOf { !followTail && list.canScrollForward } }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) followTail = false }
    }
    LaunchedEffect(list) {
        snapshotFlow { !list.canScrollForward && !list.isScrollInProgress }.collect {
            if (it) followTail = true
        }
    }
    LaunchedEffect(list, visibleMessages.size, state.generating) {
        // A new question brings the conversation back to its end, even if the person had scrolled up to read.
        if (state.generating) followTail = true
        if (conversation != null && followTail && !list.isScrollInProgress) {
            val tail = visibleMessages.size + (if (state.model == null) 1 else 0) + (if (state.generating) 1 else 0)
            list.requestScrollToItem(tail.coerceAtLeast(0), Int.MAX_VALUE)
        }
        // Anything that grows past the end (answer text, the live reasoning, its stages) is followed, not only tokens.
        if (state.generating) snapshotFlow { list.canScrollForward }.collect { more ->
            if (more && followTail && !list.isScrollInProgress && list.layoutInfo.totalItemsCount > 0) {
                list.requestScrollToItem(lastIndex, Int.MAX_VALUE)
            }
        }
    }
    val modeControl: @Composable () -> Unit = {
        TextButton(onClick = onMode) {
            Icon(NiteIcons.Tune, null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(state.model?.name ?: state.preferences.mode.name)
            Icon(NiteIcons.ExpandMore, "Choose mode", Modifier.size(18.dp))
        }
    }
    val modelAction: @Composable () -> Unit = {
        val hasModels = state.models.isNotEmpty()
        if (state.modelBusy) Text(state.runtime.label, Modifier.padding(12.dp), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge)
        else TextButton(onClick = { go(if (hasModels) Destination.Installed else Destination.Models) }) {
            Text(if (hasModels) "Activate model" else "Get a model")
        }
    }

    if (conversation == null || conversation.messages.isEmpty()) {
        val ime = WindowInsets.ime
        // Keep one home layout while the IME moves. Scroll starts at the suggestions on short windows.
        Column(
            Modifier.fillMaxSize().padding(messagePadding)
                .verticalScroll(rememberScrollState(), reverseScrolling = true)
                .padding(top = 12.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                "What would you like to explore?",
                Modifier.padding(bottom = 4.dp)
                    .drawWithContent { if (ime.getBottom(this) == 0) drawContent() }
                    .semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            modeControl()
            if (state.model == null) modelAction()
            Spacer(Modifier.height(8.dp))
            PromptStarters(setDraft)
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
      PullToNewChat(onNewChat != null && !state.generating, state.preferences.reducedMotion,
          { composerHeight.intValue + with(density) { 12.dp.roundToPx() } }, { onNewChat?.invoke() }) { pullModifier ->
        LazyColumn(
            Modifier.fillMaxSize().then(pullModifier), state = list,
            contentPadding = messagePadding,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item("mode") {
                Column {
                    if (conversation.temporary) Text("Temporary chat · not saved", Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    modeControl()
                }
            }
            if (state.model == null) item("model") { modelAction() }
            items(visibleMessages, key = { it.id }, contentType = { it.user }) { message ->
                val canRetry = !state.generating && !state.modelBusy && !state.storageError &&
                    state.model != null && conversation.messages.lastOrNull()?.id == message.id
                val done = traces[message.id]?.takeIf { it.end != null && it.steps.isNotEmpty() }
                Column {
                if (done != null) ThinkingPanel(done, live = false, reducedMotion = state.preferences.reducedMotion)
                CompositionLocalProvider(LocalWriting provides (fades && message.id == writtenId), LocalWritten provides written) { MessageView(
                    message,
                    canRegenerate = canRetry,
                    canContinue = canRetry && !message.user && !message.demo && message.incomplete,
                    continueResponse = vm::continueResponse,
                    branch = if (state.generating || conversation.temporary) null else ({ setDraft(""); vm.branch(conversation.id, message.id) }),
                    bookmarked = conversation.bookmarked,
                    regenerate = vm::regenerate,
                    openFile = openFile, openMade = openMade, picture = picture,
                    edit = if (message.user && message.text.isNotBlank() && !state.generating) ({ onEdit(message) }) else null,
                    reading = reading == message.id,
                    readAloud = { vm.reader.toggle(message.id, message.text) },
                    organize = !conversation.temporary,
                    toggleBookmark = { vm.modify(conversation.id) { it.copy(bookmarked = !it.bookmarked) } },
                    manage = { go(Destination.Branches) },
                    notice = vm::notice, off = state.toolsOff,
                ) }
                if (!message.user && conversation.messages.last().id == message.id) conversation.messages.getOrNull(conversation.messages.size - 2)?.takeIf { it.user }?.let {
                    PhoneActionCard(it.text, conversation.updatedAt, state.toolsOff, vm::notice)
                    // The model alone cannot know today's news: offer to look, where the person will miss it.
                    if (canRetry && !state.web && asksForNews(it.text) && files.documents.none { d -> conversation.id in d.chats }) TextButton(onLookUp, Modifier.offset(x = (-12).dp)) {
                        Icon(NiteIcons.Language, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Look this up on the web")
                    }
                }
                }
            }
            if (state.generating) item("stream") {
                CompositionLocalProvider(LocalWriting provides fades) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.streamingId?.let { traces[it] }?.let { ThinkingPanel(it, live = true, reducedMotion = state.preferences.reducedMotion) }
                        ?: Text(state.runtime.label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    val preview by vm.streamingPreview.collectAsStateWithLifecycle()
                    val made = state.streamingId?.let { traces[it]?.made }
                    if (made != null) { if (preview.isNotBlank()) MadeFileCard(Message(user = false, text = preview, made = made), writing = true, {}, vm::notice) }
                    else CompositionLocalProvider(LocalWritten provides written) { RichText(preview) }
                } }
            }
        }
      }
        if (canJump) {
            OutlinedIconButton(
                onClick = { scope.launch {
                    if (state.preferences.reducedMotion) list.scrollToItem(lastIndex)
                    else list.animateScrollToItem(lastIndex)
                    followTail = true
                } },
                modifier = Modifier.align(Alignment.BottomCenter).size(NiteChrome.chromeVisual)
                    .offset { IntOffset(0, -composerHeight.intValue - 12.dp.roundToPx()) },
                border = colors.chromeBorder(),
                colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = chromeSurface()),
            ) {
                Icon(NiteIcons.ArrowDownward, "Scroll to latest")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageView(
    message: Message,
    canRegenerate: Boolean,
    canContinue: Boolean,
    continueResponse: () -> Unit,
    branch: (() -> Unit)?,
    bookmarked: Boolean,
    regenerate: () -> Unit,
    openFile: (SentFile) -> Unit,
    openMade: (String) -> Unit,
    picture: (String) -> java.io.File?,
    edit: (() -> Unit)?,
    reading: Boolean,
    readAloud: () -> Unit,
    organize: Boolean,
    toggleBookmark: () -> Unit,
    manage: () -> Unit,
    notice: (String) -> Unit,
    off: Set<Tool>,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menu by remember(message.id) { mutableStateOf(false) }
    var reporting by rememberSaveable(message.id) { mutableStateOf(false) }
    var using by rememberSaveable(message.id) { mutableStateOf(false) }
    fun copy() { clipboard.setText(AnnotatedString(message.text)) }
    fun share() {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message.text)
        }, "Share message"))
    }
    val label = when {
        message.user -> "You"
        message.demo -> "NiteLM · scripted preview"
        else -> "NiteLM · AI-generated"
    }
    val menuContent: @Composable () -> Unit = {
        DropdownMenu(
            expanded = menu, onDismissRequest = { menu = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp, shadowElevation = 2.dp,
            shape = RoundedCornerShape(20.dp),
            border = MaterialTheme.colorScheme.chromeBorder(),
        ) {
            if (message.text.isNotBlank()) DropdownMenuItem(text = { Text("Copy") }, onClick = { menu = false; copy() })
            if (edit != null) DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; edit() })
            if (!message.user && !message.demo) {
                DropdownMenuItem(text = { Text("Report AI response") }, onClick = {
                    menu = false
                    reporting = true
                })
            }
            if (message.text.isNotBlank()) DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; share() })
            if (!message.user) DropdownMenuItem(text = { Text("Save or send") }, onClick = { menu = false; using = true })
            if (canRegenerate) DropdownMenuItem(text = { Text(if (message.user) "Retry response" else "Regenerate") },
                onClick = { menu = false; regenerate() })
            if (canContinue) DropdownMenuItem(text = { Text("Continue response") },
                onClick = { menu = false; continueResponse() })
            if (branch != null) DropdownMenuItem(text = { Text("Branch from here") },
                onClick = { menu = false; branch() })
            if (organize) DropdownMenuItem(text = { Text(if (bookmarked) "Remove bookmark" else "Bookmark conversation") },
                onClick = { menu = false; toggleBookmark() })
            if (organize) DropdownMenuItem(text = { Text("Manage conversation") }, onClick = { menu = false; manage() })
        }
    }
    if (message.user) {
        // Right-aligned bubble; long press opens the message actions.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            // Reference: a file is the message itself, across the chat; any words follow in their bubble.
            message.files.forEach { file ->
                if (file.picture) SentPicture(file, picture(file.id), { openFile(file) }) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
                else SentFileCard(file, userBubble(), { openFile(file) }) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
                Spacer(Modifier.height(8.dp))
            }
            if (message.text.isBlank()) Box { menuContent() }
            else Box(Modifier.padding(start = 72.dp)) {
                Text(
                    message.text,
                    Modifier.semantics { contentDescription = "$label: ${message.text}" }
                        .clip(UserBubbleShape).background(userBubble())
                        .combinedClickable(
                            onClick = {},
                            onLongClickLabel = "Message actions",
                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                        ).padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                menuContent()
            }
            if (canRegenerate) ActionIcon(NiteIcons.Refresh, "Retry response", regenerate, modifier = Modifier.size(40.dp, 48.dp))
        }
    } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (message.made != null) MadeFileCard(message, writing = false, { openMade(message.id) }, notice)
        else SelectionContainer { RichText(message.text) }
        if (message.sources.isNotEmpty()) Sources(message.sources, notice)
        if (message.incomplete) Text("Incomplete response", color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
        Row(Modifier.offset(x = (-10).dp), verticalAlignment = Alignment.CenterVertically) {
            val action = Modifier.size(40.dp, 48.dp)
            ActionIcon(NiteIcons.ContentCopy, "Copy response", ::copy, modifier = action)
            ActionIcon(if (reading) NiteIcons.Stop else NiteIcons.ReadAloud, if (reading) "Stop reading" else "Read aloud", readAloud, modifier = action)
            if (canRegenerate) ActionIcon(NiteIcons.Refresh, "Regenerate", regenerate, modifier = action)
            Box {
                ActionIcon(NiteIcons.MoreVert, "Message actions", { menu = true }, modifier = action)
                menuContent()
            }
            if (canContinue) TextButton(continueResponse) { Text("Continue") }
            // Disclosure stays visible on every model reply.
            Text(label, Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (reporting) ReportDialog(message.text) { reporting = false }
    if (using) UseAnswerSheet(message.text, off, notice) { using = false }
}

private val UserBubbleShape = RoundedCornerShape(24.dp)

@Composable
private fun userBubble(): Color = if (LocalDarkAppearance.current) NiteChrome.chromeDarkSurface else Color(0xFFF4F4F4)
