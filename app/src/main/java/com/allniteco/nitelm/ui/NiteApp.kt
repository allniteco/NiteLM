@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.allniteco.nitelm.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@Composable
fun NiteApp(state: UiState, vm: NiteViewModel) {
    var routeName by rememberSaveable { mutableStateOf(Destination.Chat.name) }
    var backStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var modelId by rememberSaveable { mutableStateOf(CandidateCatalog.models.first().id) }
    var modeSheet by rememberSaveable { mutableStateOf(false) }
    var toolsSheet by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var attachment by rememberSaveable { mutableStateOf<String?>(null) }
    val route = Destination.valueOf(routeName)
    val conversation = route == Destination.Chat || route == Destination.Focus
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    fun closeDrawer() { scope.launch { if (state.preferences.reducedMotion) drawer.snapTo(DrawerValue.Closed) else drawer.close() } }
    fun go(destination: Destination) {
        closeDrawer()
        if (route != destination) {
            backStack = ArrayList(backStack + routeName)
            routeName = destination.name
        }
    }
    fun back() {
        routeName = backStack.lastOrNull() ?: Destination.Chat.name
        backStack = ArrayList(backStack.dropLast(1))
    }
    fun openChat(id: String?) {
        val current = vm.state.value
        if (current.generating && current.activeId != id) {
            vm.notice("Stop generation before changing conversations.")
            return
        }
        if (id != current.activeId || id == null) {
            draft = ""
            attachment = null
        }
        vm.open(id)
        closeDrawer()
        routeName = Destination.Chat.name
        backStack = arrayListOf()
    }
    fun manage(id: String) {
        if (vm.state.value.generating && vm.state.value.activeId != id) {
            vm.notice("Stop generation before changing conversations.")
            return
        }
        openChat(id)
        routeName = Destination.Branches.name
        backStack = arrayListOf(Destination.Chat.name)
    }
    BackHandler(drawer.isOpen || route != Destination.Chat || backStack.isNotEmpty()) {
        if (drawer.isOpen) closeDrawer() else back()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            attachment = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected file"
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
        val dark = LocalDarkAppearance.current
        val showHomeLighting = state.ready && route == Destination.Chat && state.active?.messages.isNullOrEmpty()
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = (!imeVisible || drawer.isOpen) &&
                (route == Destination.Chat || drawer.isOpen),
            scrimColor = colors.scrim.copy(alpha = .29f),
            drawerContent = { ConversationDrawer(state, drawer, ::openChat, ::go, ::manage) },
        ) {
            Scaffold(
                modifier = Modifier.background(colors.background).homeLighting(dark, showHomeLighting),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snack) },
                topBar = {
                    Row(
                        Modifier.fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .padding(horizontal = 12.dp).heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (route == Destination.Chat) {
                            ChromeAction(Icons.Rounded.Menu, "Open navigation", { scope.launch { if (state.preferences.reducedMotion) drawer.snapTo(DrawerValue.Open) else drawer.open() } })
                        } else {
                            ChromeAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", ::back)
                        }
                        Text(
                            if (route == Destination.Chat) state.active?.title ?: "NiteLM" else route.label,
                            Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (route == Destination.Chat) {
                            ChromeAction(Icons.Outlined.Edit, "New conversation", { openChat(null) }, !state.generating)
                        }
                        if (conversation && state.active != null) {
                            ChromeAction(Icons.Outlined.MoreVert, "Manage conversation",
                                { go(Destination.Branches) })
                        }
                    }
                },
                bottomBar = {
                    if (conversation) {
                        Box(
                            Modifier.fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                                .imePadding().padding(horizontal = 16.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                                attachment?.let { name ->
                                    RowItem(name, "File preview", Icons.Outlined.AttachFile,
                                        trailing = { ActionIcon(Icons.Outlined.Close, "Remove attachment", { attachment = null }) })
                                }
                                Composer(
                                    draft, { draft = it }, state.generating, { toolsSheet = true },
                                    {
                                        if (state.generating) vm.stop()
                                        else if (vm.send(draft)) { draft = ""; attachment = null }
                                    },
                                    state.ready && !state.storageError && state.model != null && !state.modelBusy,
                                    compact = route == Destination.Focus,
                                )
                            }
                        }
                    }
                },
            ) { inset ->
                Box(Modifier.fillMaxSize().padding(inset).consumeWindowInsets(inset),
                    contentAlignment = Alignment.TopCenter) {
                    FrostedViewport(
                        Modifier.widthIn(max = 760.dp).fillMaxSize(),
                        colors.background,
                        enabled = state.ready && (!conversation || !state.active?.messages.isNullOrEmpty()),
                    ) {
                        if (!state.ready) {
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        } else when (route) {
                            Destination.Chat, Destination.Focus ->
                                ChatScreen(state, vm, route == Destination.Focus, { modeSheet = true }, ::go) { draft = it }
                            Destination.History, Destination.Projects ->
                                HistoryScreen(state, ::openChat, { go(Destination.Projects) },
                                    route == Destination.Projects, ::manage)
                            Destination.Branches -> ManageScreen(state, vm, ::openChat)
                            Destination.Models -> ModelsScreen({ modelId = it; go(Destination.Details) }, ::go)
                            Destination.Details -> ModelDetails(
                                CandidateCatalog.models.firstOrNull { it.id == modelId } ?: CandidateCatalog.models.first(), ::go)
                            Destination.Intelligence -> IntelligenceScreen(state, vm, ::go)
                            Destination.Installed, Destination.Downloads, Destination.Recommend, Destination.Hardware,
                            Destination.Configuration, Destination.Benchmarks, Destination.Import ->
                                ModelUtility(route, state, vm, ::go)
                            Destination.Settings, Destination.Personalization, Destination.Appearance, Destination.Accessibility, Destination.Privacy,
                            Destination.Storage, Destination.About -> SettingsScreen(route, state, vm, ::go)
                            else -> Workspace(route, ::go) { picker.launch(arrayOf("*/*")) }
                        }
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
                    RowItem("Installed models", icon = Icons.Outlined.Memory,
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
                Heading("Add to chat")
                RowItem("Choose a file", "Preview the file name", Icons.Outlined.AttachFile,
                    onClick = { toolsSheet = false; picker.launch(arrayOf("*/*")) })
                RowItem("Choose an intelligence mode", icon = Icons.Outlined.Tune,
                    onClick = { toolsSheet = false; modeSheet = true })
                RowItem("Manage local models", icon = Icons.Outlined.Memory,
                    onClick = { toolsSheet = false; go(Destination.Installed) })
            }
        }
    }
}

fun modeIcon(m:Mode):ImageVector=when(m){Mode.Adaptive->Icons.Outlined.Tune;Mode.Lite->Icons.Outlined.Bolt;Mode.Standard->Icons.Outlined.Layers;Mode.Advanced->Icons.Outlined.AutoAwesome;Mode.Expert->Icons.Outlined.Build;Mode.Ultra->Icons.Outlined.Memory}
@Composable
private fun Composer(
    draft: String,
    onDraft: (String) -> Unit,
    generating: Boolean,
    onTools: () -> Unit,
    onSend: () -> Unit,
    ready: Boolean,
    compact: Boolean,
) {
    Surface(
        shape = if (compact) RoundedCornerShape(12.dp) else RoundedCornerShape(26.dp),
        color = if (LocalDarkAppearance.current) Color(0xFF222222) else Color(0xFFF4F4F4),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Icons.Outlined.Add, "Attachments and tools", onTools)
            TextField(
                value = draft,
                onValueChange = onDraft,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask NiteLM") },
                maxLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            FilledIconButton(
                onClick = onSend,
                enabled = generating || (ready && draft.isNotBlank()),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    if (generating) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.Send,
                    if (generating) "Stop generation" else "Send",
                )
            }
        }
    }
}
@Composable
private fun ChatScreen(
    state: UiState,
    vm: NiteViewModel,
    focus: Boolean,
    onMode: () -> Unit,
    go: (Destination) -> Unit,
    setDraft: (String) -> Unit,
) {
    val conversation = state.active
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
    LaunchedEffect(list, conversation?.messages?.size, state.generating) {
        if (conversation != null && followTail && !list.isScrollInProgress) {
            val tail = conversation.messages.size + (if (focus) 0 else 2) +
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
            Icon(Icons.Outlined.Tune, null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(state.model?.name ?: state.preferences.mode.name)
            Icon(Icons.Outlined.ExpandMore, "Choose mode", Modifier.size(18.dp))
        }
    }
    val modelAction: @Composable () -> Unit = {
        val hasModels = state.models.isNotEmpty()
        TextButton(onClick = { go(if (hasModels) Destination.Installed else Destination.Import) }) {
            Text(if (hasModels) "Activate model" else "Import model")
        }
    }

    if (conversation == null || conversation.messages.isEmpty()) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val viewport = maxHeight
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewport)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                Mark(42.dp)
                Spacer(Modifier.height(18.dp))
                Text("What would you like to explore?", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge)
                if (!focus) modeControl()
                if (state.model == null) modelAction()
                Spacer(Modifier.height(12.dp))
                Panel(tiles = true) {
                    RowItem("Plan something", icon = Icons.Outlined.Checklist, onClick = { setDraft("Help me plan ") })
                    HorizontalDivider()
                    RowItem("Explain a topic", icon = Icons.Outlined.Lightbulb, onClick = { setDraft("Explain ") })
                    HorizontalDivider()
                    RowItem("Draft an idea", icon = Icons.Outlined.Edit, onClick = { setDraft("Help me write ") })
                }
            }
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (!focus) item("mode") { modeControl() }
            if (state.model == null) item("model") { modelAction() }
            items(conversation.messages, key = { it.id }) { message ->
                MessageView(
                    message,
                    canRegenerate = !state.generating && !state.modelBusy && state.model != null &&
                        !message.user && conversation.messages.lastOrNull()?.id == message.id,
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
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = colors.background),
            ) {
                Icon(Icons.Outlined.ArrowDownward, "Scroll to latest")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageView(
    message: Message,
    canRegenerate: Boolean,
    bookmarked: Boolean,
    regenerate: () -> Unit,
    toggleBookmark: () -> Unit,
    manage: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menu by remember(message.id) { mutableStateOf(false) }
    fun copy() { clipboard.setText(AnnotatedString(message.text)) }
    val label = when {
        message.user -> "You"
        message.demo -> "NiteLM · scripted preview"
        else -> "NiteLM"
    }
    Column(
        Modifier.fillMaxWidth().padding(start = if (message.user) 28.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!message.user) {
                Mark(22.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(label, Modifier.weight(1f).combinedClickable(
                onClick = { menu = true },
                onLongClickLabel = "Message actions",
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
            ).padding(vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
            Box {
                ActionIcon(Icons.Outlined.MoreVert, "Message actions", { menu = true })
                DropdownMenu(
                    expanded = menu, onDismissRequest = { menu = false },
                    containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, shadowElevation = 2.dp,
                ) {
                    DropdownMenuItem(text = { Text("Copy") }, onClick = { menu = false; copy() })
                    DropdownMenuItem(text = { Text("Share") }, onClick = {
                        menu = false
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, message.text)
                        }, "Share message"))
                    })
                    if (canRegenerate) DropdownMenuItem(text = { Text("Regenerate") },
                        onClick = { menu = false; regenerate() })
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
        if (!message.user) Row {
            ActionIcon(Icons.Outlined.ContentCopy, "Copy response", ::copy)
            if (canRegenerate) ActionIcon(Icons.Outlined.Refresh, "Regenerate", regenerate)
        }
    }
}

@Composable fun RichText(text:String) { var code=false;Column(verticalArrangement=Arrangement.spacedBy(6.dp)){text.lines().forEach { line->when{line.startsWith("```")->code=!code;code->Text(line,fontFamily=FontFamily.Monospace,modifier=Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).horizontalScroll(rememberScrollState()).padding(horizontal=8.dp));line.startsWith("#")->Text(line.trimStart('#',' '),style=MaterialTheme.typography.titleLarge);line.startsWith("- ")->Text("•  "+line.drop(2));line.isNotBlank()->Text(line.replace("**",""),style=MaterialTheme.typography.bodyLarge)}}} }
