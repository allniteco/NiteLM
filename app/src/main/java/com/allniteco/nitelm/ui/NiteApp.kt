@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.allniteco.nitelm.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import com.allniteco.nitelm.R
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.allniteco.nitelm.core.*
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
import kotlinx.coroutines.launch

@Composable
fun NiteApp(
    state: UiState,
    vm: NiteViewModel,
    legacyLaunch: Boolean = false,
    launchReleased: Boolean = true,
) {
    var routeName by rememberSaveable { mutableStateOf(Destination.Chat.name) }
    var backStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var modelId by rememberSaveable { mutableStateOf(CandidateCatalog.models.first().id) }
    var modeSheet by rememberSaveable { mutableStateOf(false) }
    var toolsSheet by rememberSaveable { mutableStateOf(false) }
    val draft = rememberTextFieldState()
    val composerHeight = remember { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun dismissComposer() {
        focusManager.clearFocus()
        keyboard?.hide()
    }
    val route = Destination.entries.firstOrNull { it.name == routeName } ?: Destination.Chat
    val conversation = route == Destination.Chat || route == Destination.Focus
    val motion = remember { SeekableTransitionState(route) }
    val transition = rememberTransition(motion, label = "Soft Slide")
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    LaunchedEffect(route, state.preferences.reducedMotion) {
        if (state.preferences.reducedMotion) motion.snapTo(route) else motion.animateTo(route)
    }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val drawerWidth = remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    fun closeDrawer() { scope.launch { if (state.preferences.reducedMotion) drawer.snapTo(DrawerValue.Closed) else drawer.close() } }
    fun go(destination: Destination) {
        closeDrawer()
        if (routeName != destination.name) {
            dismissComposer()
            forward = true
            backStack = ArrayList(backStack + routeName)
            routeName = destination.name
        }
    }
    fun back() {
        dismissComposer()
        forward = false
        routeName = backStack.lastOrNull() ?: Destination.Chat.name
        backStack = ArrayList(backStack.dropLast(1))
    }
    fun switchHomeDestination(destination: Destination) {
        if (destination == route) return
        when {
            route == Destination.Chat -> go(destination)
            destination == Destination.Chat -> back()
            else -> {
                dismissComposer()
                forward = destination == Destination.Settings
                routeName = destination.name
            }
        }
    }
    fun openChat(id: String?) {
        val current = vm.state.value
        if (current.generating && current.activeId != id) {
            vm.notice("Stop generation before changing conversations.")
            return
        }
        if (id != current.activeId || id == null) {
            draft.clearText()
        }
        dismissComposer()
        vm.open(id)
        closeDrawer()
        forward = false
        routeName = Destination.Chat.name
        backStack = arrayListOf()
    }
    fun manage(id: String) {
        if (vm.state.value.generating && vm.state.value.activeId != id) {
            vm.notice("Stop generation before changing conversations.")
            return
        }
        openChat(id)
        forward = true
        routeName = Destination.Branches.name
        backStack = arrayListOf(Destination.Chat.name)
    }
    BackHandler(drawer.isOpen && state.preferences.reducedMotion) { closeDrawer() }
    PredictiveBackHandler(!drawer.isOpen && !imeVisible && (route != Destination.Chat || backStack.isNotEmpty())) { gesture ->
        val previous = Destination.entries.firstOrNull { it.name == backStack.lastOrNull() } ?: Destination.Chat
        forward = false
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
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        state.notice?.let { notice ->
            snack.showSnackbar(notice)
            if (vm.state.value.notice == notice) vm.notice(null)
        }
    }

    NiteTheme(state.preferences) {
        val colors = MaterialTheme.colorScheme
        val emptyChat = state.ready && state.active?.messages.isNullOrEmpty()
        val showEmptyHome = emptyChat && route == Destination.Chat
        val showDock = showEmptyHome || (emptyChat &&
            (route == Destination.Models || route == Destination.Settings) &&
            backStack.singleOrNull() == Destination.Chat.name)
        val dockBottom = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom)
        val safeBottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        val safeSides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        val composerBottom = if (showEmptyHome) {
            safeBottom.union(dockBottom.add(WindowInsets(bottom = HomeDockClearance)))
        } else safeBottom
        val haze = remember { HazeState() }
        val canBlur = rememberBackdropBlur()
        val canBlurDrawer = canBlur && LocalConfiguration.current.screenWidthDp.dp > NiteChrome.drawerMaxWidth
        val drawerBackdrop = remember { HazeState() }
        val reveal = remember(drawer) {
            derivedStateOf {
                val width = drawerWidth.intValue
                val offset = drawer.currentOffset
                if (width > 0 && offset.isFinite()) (1f + offset / width).coerceIn(0f, 1f) else 0f
            }
        }
        val drawerVisible by remember(drawer) {
            derivedStateOf { reveal.value > 0f }
        }
        val parallaxDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
        val headerInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        val headerHeight = headerInsets.asPaddingValues().calculateTopPadding() + NiteChrome.headerHeight
        Box(Modifier.fillMaxSize().background(colors.background)) {
            ModalNavigationDrawer(
                drawerState = drawer,
                gesturesEnabled = (!imeVisible || drawer.isOpen) &&
                    (route == Destination.Chat || drawer.isOpen),
                scrimColor = colors.scrim.copy(alpha = .29f),
                drawerContent = {
                    ConversationDrawer(state, drawer, ::openChat, ::go, ::manage, ::closeDrawer,
                        backdrop = drawerBackdrop.takeIf { canBlurDrawer && drawerVisible },
                    ) { drawerWidth.intValue = it }
                },
            ) {
                Box(Modifier.fillMaxSize()
                    .graphicsLayer {
                        val progress = if (state.preferences.reducedMotion) 0f else reveal.value
                        translationX = 22.dp.toPx() * progress * parallaxDirection
                        scaleX = 1f - .015f * progress
                        scaleY = scaleX
                    }
                    .then(if (canBlurDrawer && drawerVisible) Modifier.hazeSource(drawerBackdrop) else Modifier)) {
                    Box(
                        Modifier.fillMaxSize()
                            .then(if (canBlur && !showEmptyHome) Modifier.hazeSource(haze) else Modifier)
                            .windowInsetsPadding(if (showEmptyHome) safeSides else safeSides.union(safeBottom))
                            .padding(bottom = if (showDock && !showEmptyHome && !imeVisible) HomeDockClearance else 0.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        transition.AnimatedContent(
                            modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().clipToBounds(),
                            transitionSpec = {
                                if (state.preferences.reducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    val direction = if (forward) 1 else -1
                                    val enter = slideInHorizontally(spring(dampingRatio = .94f, stiffness = 560f)) {
                                        it * direction / 10
                                    } + fadeIn(tween(180, easing = FastOutSlowInEasing))
                                    val exit = slideOutHorizontally(spring(dampingRatio = 1f, stiffness = 620f)) {
                                        -it * direction / 15
                                    } + fadeOut(tween(140))
                                    (enter togetherWith exit).apply { targetContentZIndex = if (forward) 1f else -1f }
                                }
                            },
                        ) { screen ->
                            Box(Modifier.fillMaxSize()) {
                                CompositionLocalProvider(LocalPageTopPadding provides headerHeight) {
                                    if (!state.ready) {
                                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                                    } else when (screen) {
                                        Destination.Chat -> {
                                            if (emptyChat) {
                                                if (launchReleased && !imeVisible) {
                                                    EmptyHome(
                                                        state,
                                                        Modifier.fillMaxSize().windowInsetsPadding(dockBottom)
                                                            .padding(top = headerHeight, bottom = HomeDockClearance + NiteChrome.actionTarget + 8.dp),
                                                        onMode = { modeSheet = true },
                                                        go = ::go,
                                                    )
                                                }
                                            } else {
                                                ChatScreen(state, vm, false, composerHeight, { modeSheet = true }, ::go, draft::setTextAndPlaceCursorAtEnd)
                                            }
                                        }
                                        Destination.Focus ->
                                            ChatScreen(state, vm, true, composerHeight, { modeSheet = true }, ::go, draft::setTextAndPlaceCursorAtEnd)
                                        Destination.History, Destination.Projects ->
                                            HistoryScreen(state, ::openChat, { go(Destination.Projects) },
                                                screen == Destination.Projects, ::manage)
                                        Destination.Branches -> ManageScreen(state, vm, ::openChat)
                                        Destination.Models -> ModelsScreen(state, vm, { modelId = it; go(Destination.Details) }, ::go)
                                        Destination.Details -> ModelDetails(
                                            CandidateCatalog.models.firstOrNull { it.id == modelId } ?: CandidateCatalog.models.first(), ::go)
                                        Destination.Intelligence -> IntelligenceScreen(state, vm, ::go)
                                        Destination.Installed, Destination.Downloads, Destination.Recommend, Destination.Hardware,
                                        Destination.Configuration, Destination.Benchmarks, Destination.Import ->
                                            ModelUtility(screen, state, vm, ::go)
                                        Destination.Settings, Destination.Personalization, Destination.Appearance, Destination.Accessibility, Destination.Privacy,
                                        Destination.Storage, Destination.About -> SettingsScreen(screen, state, vm, ::go)
                                    }
                                }
                            }
                        }
                    }
                    val activeChat = state.active
                    val canManage = conversation && activeChat != null && !showEmptyHome
                    Box(
                        Modifier.fillMaxWidth().align(Alignment.TopCenter)
                            .then(if (showEmptyHome) Modifier else Modifier.frostedTop(haze, colors.background, canBlur)),
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .windowInsetsPadding(headerInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                                .padding(horizontal = NiteChrome.headerGutter).heightIn(min = NiteChrome.headerHeight),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val actionWidth = NiteChrome.actionTarget * (if (route == Destination.Chat && canManage) 2 else 1)
                            Box(Modifier.width(actionWidth)) {
                                if (route == Destination.Chat) {
                                    ChromeAction(NiteIcons.Menu, "Open navigation", {
                                        scope.launch {
                                            if (state.preferences.reducedMotion) drawer.snapTo(DrawerValue.Open) else drawer.open()
                                        }
                                    })
                                } else {
                                    ChromeAction(NiteIcons.ArrowBack, "Back", ::back)
                                }
                            }
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                if (!showEmptyHome) Surface(
                                    shape = NiteChrome.capsule,
                                    color = chromeSurface(),
                                    border = colors.chromeBorder(),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {

                                        Text(
                                            if (route == Destination.Chat) activeChat?.title ?: "NiteLM" else route.label,
                                            Modifier.semantics { heading() },
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            Row(Modifier.width(actionWidth)) {
                                if (route == Destination.Chat) {
                                    ChromeAction(NiteIcons.Edit, "New conversation", { openChat(null) }, !state.generating)
                                }
                                if (canManage) {
                                    ChromeAction(NiteIcons.MoreVert, "Manage conversation", { go(Destination.Branches) })
                                }
                            }
                        }
                    }
                    if (conversation) {
                        val margins = if (showEmptyHome) PaddingValues(horizontal = NiteChrome.composerMargin)
                        else rememberComposerPadding(collapsed = NiteChrome.composerMargin, expanded = NiteChrome.composerFocusedMargin)
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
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
                                Composer(
                                    draft, state.generating, {
                                        dismissComposer()
                                        toolsSheet = true
                                    },
                                    {
                                        if (state.generating) vm.stop()
                                        else if (vm.send(draft.text.toString())) { draft.clearText() }
                                    },
                                    state.ready && !state.storageError && state.model != null && !state.modelBusy,
                                    haze.takeIf { canBlur && !showEmptyHome },
                                    stableGeometry = showEmptyHome,
                                )
                            }
                        }
                    }
                    if (showDock && !imeVisible) {
                        HomeDock(
                            route, ::switchHomeDestination,
                            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(dockBottom.union(safeSides)),
                        )
                    }
                    SnackbarHost(
                        snack,
                        Modifier.align(Alignment.BottomCenter)
                            .windowInsetsPadding((if (conversation) composerBottom else safeBottom).union(safeSides))
                            .offset { IntOffset(0, -(if (conversation) composerHeight.intValue else 0) - 8.dp.roundToPx()) },
                    )
                }
            }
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
                            modifier = Modifier.size(88.dp),
                        )
                    }
                }
            }
        }
        if (modeSheet) ModalBottomSheet(
            onDismissRequest = { modeSheet = false }, containerColor = colors.surface, tonalElevation = 0.dp,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Heading("Intelligence mode", "Local inference uses the settings under Inference Configuration.")
                Spacer(Modifier.height(12.dp))
                Panel(tiles = true) {
                    Mode.entries.forEachIndexed { index, mode ->
                        if (index > 0) HorizontalDivider()
                        RowItem(mode.name, mode.description, modeIcon(mode),
                            trailing = { RadioButton(state.preferences.mode == mode, onClick = null) },
                            onClick = { vm.preferences { it.copy(mode = mode) }; modeSheet = false })
                    }
                    HorizontalDivider()
                    RowItem("Installed models", icon = NiteIcons.Memory,
                        onClick = { modeSheet = false; go(Destination.Installed) })
                }
            }
        }
        if (toolsSheet) ModalBottomSheet(
            onDismissRequest = { toolsSheet = false }, containerColor = colors.surface, tonalElevation = 0.dp,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Heading("Chat tools")
                if (showEmptyHome) {
                    Section(stringResource(R.string.home_prompt_starters))
                    PromptStarters { prompt ->
                        toolsSheet = false
                        draft.setTextAndPlaceCursorAtEnd(prompt)
                    }
                }
                RowItem("Import a GGUF model", "Install a model from local storage", NiteIcons.AttachFile,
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun rememberComposerPadding(
    collapsed: Dp,
    expanded: Dp,
    expandedBottom: Dp = 0.dp,
): PaddingValues {
    val ime = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    val reducedMotion = LocalReducedMotion.current
    return remember(ime, source, target, density, reducedMotion, collapsed, expanded, expandedBottom) {
        object : PaddingValues {
            private fun progress(): Float {
                val current = ime.getBottom(density)
                if (reducedMotion) return if (current > 0) 1f else 0f
                if (current == 0) return 0f
                return current.toFloat() / maxOf(current, source.getBottom(density), target.getBottom(density))
            }

            private fun horizontal() = collapsed + (expanded - collapsed) * progress()
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = horizontal()
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = horizontal()
            override fun calculateTopPadding() = 0.dp
            override fun calculateBottomPadding() = if (expandedBottom == 0.dp) 0.dp else expandedBottom * progress()
        }
    }
}

@Composable
private fun Composer(
    draft: TextFieldState,
    generating: Boolean,
    onTools: () -> Unit,
    onSend: () -> Unit,
    ready: Boolean,
    backdrop: HazeState?,
    stableGeometry: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor = colors.onSurface
    val surface = chromeSurface()
    val inputPadding = if (stableGeometry) PaddingValues(horizontal = 56.dp)
    else rememberComposerPadding(collapsed = 56.dp, expanded = 14.dp, expandedBottom = 48.dp)
    val empty by remember(draft) { derivedStateOf { draft.text.isEmpty() } }
    val canSend by remember(draft) { derivedStateOf { draft.text.isNotBlank() } }
    var focused by remember { mutableStateOf(false) }
    val shape = NiteChrome.composerShape
    Surface(
        modifier = Modifier.testTag("floating-composer")
            .clip(shape)
            .then(if (backdrop == null) Modifier else Modifier.frostedComposer(backdrop, surface, colors.background)),
        shape = shape,
        border = colors.chromeBorder(focused),
        color = if (backdrop == null) surface else Color.Transparent,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = if (stableGeometry) 1.dp else 4.dp)) {
            BasicTextField(
                state = draft,
                modifier = Modifier.fillMaxWidth().padding(inputPadding)
                    .onFocusChanged { focused = it.hasFocus },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = contentColor),
                cursorBrush = SolidColor(colors.primary),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                decorator = { field ->
                    Box(
                        Modifier.heightIn(min = 48.dp).padding(vertical = 9.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (empty) Text("Ask NiteLM", color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge)
                        field()
                    }
                },
            )
            ActionIcon(
                NiteIcons.Add, "Chat tools", onTools,
                modifier = Modifier.align(Alignment.BottomStart),
            )
            FilledIconButton(
                onClick = onSend,
                enabled = generating || (ready && canSend),
                modifier = Modifier.align(Alignment.BottomEnd).size(NiteChrome.actionTarget),
            ) {
                Icon(
                    if (generating) NiteIcons.Stop else NiteIcons.Send,
                    if (generating) "Stop generation" else "Send",
                )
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
    focus: Boolean,
    composerHeight: IntState,
    onMode: () -> Unit,
    go: (Destination) -> Unit,
    setDraft: (String) -> Unit,
) {
    val topPadding = LocalPageTopPadding.current
    val density = LocalDensity.current
    val messagePadding = remember(topPadding, density, composerHeight) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 20.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 20.dp
            override fun calculateTopPadding() = topPadding + 8.dp
            override fun calculateBottomPadding() = with(density) {
                composerHeight.intValue.toDp().coerceAtLeast(56.dp) + 12.dp
            }
        }
    }
    val conversation = state.active
    val visibleMessages = remember(conversation?.messages, state.streamingId) {
        conversation?.messages.orEmpty().filterNot { it.id == state.streamingId }
    }
    val colors = MaterialTheme.colorScheme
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
        if (conversation != null && followTail && !list.isScrollInProgress) {
            val tail = visibleMessages.size + (if (focus) 0 else 2) +
                (if (state.model == null) 1 else 0) + (if (state.generating) 1 else 0) - 1
            list.requestScrollToItem(tail.coerceAtLeast(0))
        }
        if (state.generating) vm.streamingPreview.collect {
            if (followTail && !list.isScrollInProgress && list.layoutInfo.totalItemsCount > 0) {
                list.requestScrollToItem(lastIndex)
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
        TextButton(onClick = { go(if (hasModels) Destination.Installed else Destination.Models) }) {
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
            if (!focus) modeControl()
            if (state.model == null) modelAction()
            Spacer(Modifier.height(8.dp))
            PromptStarters(setDraft)
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = messagePadding,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (!focus) item("mode") { modeControl() }
            if (state.model == null) item("model") { modelAction() }
            items(visibleMessages, key = { it.id }, contentType = { it.user }) { message ->
                val canRetry = !state.generating && !state.modelBusy && !state.storageError &&
                    state.model != null && conversation.messages.lastOrNull()?.id == message.id
                MessageView(
                    message,
                    canRegenerate = canRetry,
                    canContinue = canRetry && !message.user && !message.demo && message.incomplete,
                    continueResponse = vm::continueResponse,
                    branch = if (state.generating) null else ({ setDraft(""); vm.branch(conversation.id, message.id) }),
                    bookmarked = conversation.bookmarked,
                    regenerate = vm::regenerate,
                    toggleBookmark = { vm.modify(conversation.id) { it.copy(bookmarked = !it.bookmarked) } },
                    manage = { go(Destination.Branches) },
                )
            }
            if (state.generating) item("stream") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(state.runtime.label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    val preview by vm.streamingPreview.collectAsStateWithLifecycle()
                    RichText(preview)
                }
            }
            if (!focus) item("focus") { TextButton(onClick = { go(Destination.Focus) }) { Text("Focus") } }
        }
        if (canJump) {
            OutlinedIconButton(
                onClick = { scope.launch {
                    if (state.preferences.reducedMotion) list.scrollToItem(lastIndex)
                    else list.animateScrollToItem(lastIndex)
                    followTail = true
                } },
                modifier = Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, -composerHeight.intValue - 8.dp.roundToPx()) },
                colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = colors.background),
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
    toggleBookmark: () -> Unit,
    manage: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menu by remember(message.id) { mutableStateOf(false) }
    var reporting by rememberSaveable(message.id) { mutableStateOf(false) }
    fun copy() { clipboard.setText(AnnotatedString(message.text)) }
    val label = when {
        message.user -> "You"
        message.demo -> "NiteLM · scripted preview"
        else -> "NiteLM · AI-generated"
    }
    Column(
        Modifier.fillMaxWidth().padding(start = if (message.user) 28.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).combinedClickable(
                onClick = { menu = true },
                onLongClickLabel = "Message actions",
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
            ).padding(vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
            Box {
                ActionIcon(NiteIcons.MoreVert, "Message actions", { menu = true })
                DropdownMenu(
                    expanded = menu, onDismissRequest = { menu = false },
                    containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, shadowElevation = 2.dp,
                ) {
                    DropdownMenuItem(text = { Text("Copy") }, onClick = { menu = false; copy() })
                    if (!message.user && !message.demo) {
                        DropdownMenuItem(text = { Text("Report AI response") }, onClick = {
                            menu = false
                            reporting = true
                        })
                    }
                    DropdownMenuItem(text = { Text("Share") }, onClick = {
                        menu = false
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, message.text)
                        }, "Share message"))
                    })
                    if (canRegenerate) DropdownMenuItem(text = { Text(if (message.user) "Retry response" else "Regenerate") },
                        onClick = { menu = false; regenerate() })
                    if (canContinue) DropdownMenuItem(text = { Text("Continue response") },
                        onClick = { menu = false; continueResponse() })
                    if (branch != null) DropdownMenuItem(text = { Text("Branch from here") },
                        onClick = { menu = false; branch() })
                    DropdownMenuItem(text = { Text(if (bookmarked) "Remove bookmark" else "Bookmark conversation") },
                        onClick = { menu = false; toggleBookmark() })
                    DropdownMenuItem(text = { Text("Manage conversation") }, onClick = { menu = false; manage() })
                }
            }
        }
        SelectionContainer {
            if (message.user) Text(message.text, style = MaterialTheme.typography.bodyLarge)
            else RichText(message.text)
        }
        if (message.incomplete && !message.user) Text("Incomplete response", style = MaterialTheme.typography.labelMedium)
        if (!message.user || canRegenerate) Row {
            if (!message.user) ActionIcon(NiteIcons.ContentCopy, "Copy response", ::copy)
            if (canRegenerate) ActionIcon(NiteIcons.Refresh, if (message.user) "Retry response" else "Regenerate", regenerate)
            if (canContinue) TextButton(continueResponse) { Text("Continue") }
        }
    }
    if (reporting) ReportDialog(message.text) { reporting = false }
}
