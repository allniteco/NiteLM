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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.HazeTint
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.allniteco.nitelm.core.*

@Composable fun NiteApp(s:UiState,vm:NiteViewModel) {
    var routeName by rememberSaveable { mutableStateOf(Destination.Chat.name) }
    var stack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var modelId by rememberSaveable { mutableStateOf(CandidateCatalog.models.first().id) }
    var modeSheet by rememberSaveable { mutableStateOf(false) }
    var toolsSheet by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var homeSelection by remember { mutableIntStateOf(0) }
    var attachment by rememberSaveable { mutableStateOf<String?>(null) }
    val route=Destination.valueOf(routeName)
    NiteTheme(s.preferences, focus = route == Destination.Focus) {
    fun go(d:Destination) { if(d!=route) { stack=ArrayList(stack+routeName); routeName=d.name } }
    fun back() { if(stack.isNotEmpty()) { routeName=stack.last(); stack=ArrayList(stack.dropLast(1)) } else routeName=Destination.Chat.name }
    fun chat(id:String?) { if(s.generating && id!=s.activeId) {vm.notice("Stop generation before changing conversations."); return}; vm.open(id); routeName=Destination.Chat.name;stack=arrayListOf();draft="";attachment=null }
    BackHandler(route!=Destination.Chat || stack.isNotEmpty()) { back() }
        val haze = rememberHazeState()
        val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        fun selectTab(destination: Destination) {
            val current = vm.state.value
            if (destination == Destination.Chat && !current.generating) {
                if (current.activeId != null) {
                    vm.open(null)
                    draft = ""
                    attachment = null
                }
                stack = arrayListOf()
                routeName = Destination.Chat.name
                homeSelection++
                return
            }
            if (route == destination) return
            stack = arrayListOf()
            routeName = destination.name
        }
        val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) { attachment=uri.lastPathSegment?.substringAfterLast('/') ?: "Selected file"; vm.notice("Attachment selected. File analysis is unavailable in this release.") } }
        val snack=remember { SnackbarHostState() }
        LaunchedEffect(s.notice) { s.notice?.let { snack.showSnackbar(it);vm.notice(null) } }
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snack) },
                topBar = {
                    val base = MaterialTheme.colorScheme.background
                    val glass = if (canFrostChrome()) Modifier.hazeEffect(haze) {
                        blurRadius = 18.dp
                        tints = listOf(HazeTint(base.copy(alpha = .66f)))
                        noiseFactor = .03f
                    } else Modifier.background(base)
                    Row(
                        Modifier.fillMaxWidth().clipToBounds().then(glass)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .padding(horizontal = 12.dp, vertical = 4.dp).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!route.isPrimaryTab() || stack.isNotEmpty()) {
                            ActionIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", ::back)
                        }
                        if (route == Destination.Chat) {
                            Mark(32.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            if (route == Destination.Chat) "NiteLM" else route.label,
                            Modifier.weight(1f),
                            style = (if (route == Destination.Chat) MaterialTheme.typography.titleLarge
                                else MaterialTheme.typography.headlineMedium).copy(fontWeight = FontWeight.ExtraBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (route == Destination.Chat) {
                            ActionIcon(Icons.Outlined.History, "Conversation history", { go(Destination.History) })
                            ActionIcon(Icons.Outlined.Add, "New conversation", { chat(null) }, !s.generating)
                        } else if (route == Destination.Focus) {
                            ActionIcon(Icons.Outlined.MoreVert, "Manage conversation", { go(Destination.Branches) })
                        }
                    }
                },
                bottomBar = {
                    Column(
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .imePadding().padding(horizontal = 16.dp),
                    ) {
                        if (route == Destination.Chat || route == Destination.Focus) {
                            attachment?.let { name ->
                                RowItem(name, "Attachment preview only", Icons.Outlined.AttachFile,
                                    trailing = { ActionIcon(Icons.Outlined.Close, "Remove attachment", { attachment = null }) })
                            }
                            Composer(
                                draft, { draft = it }, s.generating, { toolsSheet = true },
                                { if (s.generating) vm.stop() else if (vm.send(draft)) draft = "" },
                                s.ready && !s.storageError && s.model != null && !s.modelBusy,
                                compact = route == Destination.Focus,
                            )
                            if (route == Destination.Focus || keyboardVisible) Spacer(Modifier.height(8.dp))
                        }
                        if (route.isPrimaryTab() && !keyboardVisible) GlassDock(route, haze) { destination -> selectTab(destination) }
                    }
                },
            ) { inset ->
                Box(Modifier.fillMaxSize().hazeSource(haze)) {
                    AuroraBackground(Modifier.fillMaxSize())
                    val dockOverlaysPage = route != Destination.Chat && route.isPrimaryTab() && !keyboardVisible
                    val direction = LocalLayoutDirection.current
                    val pageInsets = PaddingValues(
                        start = inset.calculateStartPadding(direction),
                        end = inset.calculateEndPadding(direction),
                        bottom = if (dockOverlaysPage) 0.dp else inset.calculateBottomPadding(),
                    )
                    val dockClearance = if (dockOverlaysPage) inset.calculateBottomPadding() else 0.dp
                    CompositionLocalProvider(
                        LocalDockClearance provides dockClearance,
                        LocalHeaderClearance provides inset.calculateTopPadding(),
                    ) {
                        Box(Modifier.fillMaxSize().padding(pageInsets).consumeWindowInsets(inset)) {
                            if(!s.ready) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                            else when(route) {
                                Destination.Chat,Destination.Focus -> ChatScreen(s,vm,route==Destination.Focus,homeSelection,{modeSheet=true},{go(it)},{draft=it})
                                Destination.History,Destination.Projects -> HistoryScreen(s,{chat(it)}, {go(Destination.Projects)},route==Destination.Projects,{id->if(s.generating && s.activeId!=id) vm.notice("Stop generation before managing another conversation.") else {vm.open(id);go(Destination.Branches)}})
                                Destination.Branches -> ManageScreen(s,vm,{chat(it)})
                                Destination.Models -> ModelsScreen({modelId=it;go(Destination.Details)},{go(it)})
                                Destination.Details -> ModelDetails(CandidateCatalog.models.firstOrNull {it.id==modelId} ?: CandidateCatalog.models.first(),{go(it)})
                                Destination.Intelligence -> IntelligenceScreen(s,vm,{go(it)})
                                Destination.Installed,Destination.Downloads,Destination.Recommend,Destination.Hardware,Destination.Configuration,Destination.Benchmarks,Destination.Import -> ModelUtility(route,s,vm,{go(it)})
                                Destination.Settings,Destination.Appearance,Destination.Accessibility,Destination.Privacy,Destination.Storage,Destination.About -> SettingsScreen(route,s,vm,{go(it)})
                                else -> Workspace(route,{go(it)},{picker.launch(arrayOf("*/*"))})
                            }
                        }
                    }
                }
            }
            if(modeSheet) ModalBottomSheet(onDismissRequest={modeSheet=false}, shape=ContinuousRoundedShape(28.dp), containerColor=MaterialTheme.colorScheme.surface) { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) { Heading("Intelligence Mode","The local CPU runtime uses Inference Configuration. Mode preferences are saved for future runtimes."); Mode.entries.forEach { m-> RowItem(m.name,m.description,modeIcon(m),trailing={RadioButton(s.preferences.mode==m,onClick={vm.preferences{it.copy(mode=m)};modeSheet=false})},onClick={vm.preferences{it.copy(mode=m)};modeSheet=false}) }; RowItem("Model Store","Browse candidate models",Icons.Outlined.Storefront,onClick={modeSheet=false;go(Destination.Models)});Spacer(Modifier.height(16.dp)) } }
            if(toolsSheet) ModalBottomSheet(onDismissRequest={toolsSheet=false}, shape=ContinuousRoundedShape(28.dp), containerColor=MaterialTheme.colorScheme.surface) { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { Heading("Attachments & tools","Available actions and future capabilities"); val items=listOf("Attach file" to Icons.Outlined.AttachFile,"Knowledge" to Icons.Outlined.Description,"Voice" to Icons.Outlined.Mic,"Vision" to Icons.Outlined.CameraAlt,"Research" to Icons.Outlined.Science,"Model Store" to Icons.Outlined.Storefront,"Intelligence" to Icons.Outlined.Tune,"Settings" to Icons.Outlined.Settings); items.forEach { (name,icon)->RowItem(name,icon=icon,onClick={toolsSheet=false;when(name){"Attach file"->picker.launch(arrayOf("*/*"));"Knowledge"->go(Destination.Knowledge);"Voice"->go(Destination.Voice);"Vision"->go(Destination.Vision);"Research"->go(Destination.Research);"Model Store"->go(Destination.Models);"Intelligence"->go(Destination.Intelligence);else->go(Destination.Settings)}}) };Spacer(Modifier.height(20.dp)) } }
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
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = if (compact) RoundedCornerShape(12.dp) else ContinuousRoundedShape(24.dp),
        color = colors.surface,
        border = BorderStroke(.6.dp, colors.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Icons.Outlined.GridView, "Attachments and tools", onTools)
            TextField(
                value = draft,
                onValueChange = onDraft,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask NiteLM") },
                maxLines = 4,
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
@Composable fun ChatScreen(s:UiState,vm:NiteViewModel,focus:Boolean,homeSelection:Int,onMode:()->Unit,go:(Destination)->Unit,setDraft:(String)->Unit) {
    val active=s.active;val list=rememberLazyListState();val clip=LocalClipboardManager.current
    val homeScroll = rememberScrollState()
    LaunchedEffect(homeSelection) { if (homeSelection > 0) homeScroll.scrollTo(0) }
    var followTail by remember(active?.id) { mutableStateOf(true) }
    LaunchedEffect(list, active?.id) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) followTail = false }
    }
    LaunchedEffect(list, active?.id) {
        snapshotFlow { !list.canScrollForward && !list.isScrollInProgress }.collect {
            if (it) followTail = true
        }
    }
    LaunchedEffect(s.streaming.length, active?.messages?.size, followTail) {
        if (followTail && !list.isScrollInProgress && list.layoutInfo.totalItemsCount > 0) {
            list.scrollToItem(list.layoutInfo.totalItemsCount - 1)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
        val headerSpace = LocalHeaderClearance.current + 12.dp
        val modeTile: @Composable () -> Unit = {
            Panel(selected = true, tiles = true) {
                RowItem(
                    "${s.preferences.mode.name} · Local first",
                    s.model?.let { "${it.name} · ${s.runtime.label}" } ?: s.runtime.label,
                    modeIcon(s.preferences.mode),
                    trailing = { Icon(Icons.Outlined.ExpandMore, "Choose mode") },
                    onClick = onMode,
                )
            }
        }
        if(active==null || active.messages.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(homeScroll).padding(top = headerSpace, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!focus) {
                    modeTile()
                    ChatHomeCard(s, go)
                }
                QuickStarts(go, setDraft)
            }
        } else LazyColumn(Modifier.weight(1f),state=list,contentPadding=PaddingValues(top=headerSpace,bottom=12.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if (!focus) item("mode") { modeTile() }
            if (s.model == null) item("model") {
                TextButton(onClick = { go(if (s.models.isEmpty()) Destination.Import else Destination.Installed) }) {
                    Text(if (s.models.isEmpty()) "Import model" else "Activate model")
                }
            }
            items(active.messages,key={it.id}) { m-> MessageView(m); if(!m.user) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){ActionIcon(Icons.Outlined.ContentCopy,"Copy response",{clip.setText(AnnotatedString(m.text))});ActionIcon(Icons.Outlined.Refresh,"Regenerate",{vm.regenerate()},!s.generating && !s.modelBusy && s.model != null && active.messages.lastOrNull()?.id==m.id);ActionIcon(Icons.Outlined.BookmarkBorder,"Bookmark conversation",{vm.modify(active.id){it.copy(bookmarked=!it.bookmarked)}});ActionIcon(Icons.Outlined.MoreVert,"Conversation options",{go(Destination.Branches)})} }
            if(s.generating) item("stream") { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){Mark(32.dp);Text(s.runtime.label,style=MaterialTheme.typography.titleSmall);Spacer(Modifier.weight(1f));TextButton(onClick={vm.stop()}){Text("Stop")}};if(!s.preferences.reducedMotion) LinearProgressIndicator(Modifier.fillMaxWidth());RichText(s.streaming) }
            item("actions"){Row{TextButton(onClick={go(Destination.Branches)}){Text("Manage conversation")};if(!focus)TextButton(onClick={go(Destination.Focus)}){Text("Focus")}}}
        }
    }
}
@Composable
private fun ChatHomeCard(state: UiState, go: (Destination) -> Unit) {
    val shape = ContinuousRoundedShape(28.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF101E38), Color(0xFF214978), Color(0xFF263657))))
            .border(.6.dp, Color.White.copy(alpha = .32f), shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Mark(32.dp)
            Text(state.model?.name ?: "On-device intelligence", color = Color(0xFFD1E4FF),
                style = MaterialTheme.typography.titleSmall)
        }
        Text("What would you like to explore?", Modifier.semantics { heading() },
            color = Color.White, style = MaterialTheme.typography.headlineMedium)
        val modelMissing = state.model == null
        if (modelMissing) {
            val importNeeded = state.models.isEmpty()
            FilledTonalButton(onClick = { go(if (importNeeded) Destination.Import else Destination.Installed) },
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFD1E4FF), contentColor = Color(0xFF002A61))) {
                Text(if (importNeeded) "Import model" else "Activate model")
            }
        } else {
            Text(state.runtime.label, color = Color(0xFFD1E4FF), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun QuickStarts(go: (Destination) -> Unit, setDraft: (String) -> Unit) {
    Panel(tiles = true) {
        RowItem("Plan", "Organize tasks or ideas", Icons.Outlined.AutoAwesome,
            onClick = { setDraft("Help me plan ") })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RowItem("Understand", "Explain or summarize", Icons.Outlined.Description,
            onClick = { setDraft("Explain ") })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RowItem("Create", "Write, code, or design", Icons.Outlined.Code,
            onClick = { setDraft("Help me create ") })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RowItem("Tune intelligence", icon = Icons.Outlined.Tune, onClick = { go(Destination.Intelligence) })
    }
}
@Composable fun MessageView(m:Message) { Column(verticalArrangement=Arrangement.spacedBy(6.dp)) { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){if(m.user) Icon(Icons.Outlined.Person,null,tint=MaterialTheme.colorScheme.primary) else Mark(28.dp);Text(if(m.user)"You" else if(m.demo)"NiteLM · scripted preview" else "NiteLM",style=MaterialTheme.typography.titleMedium)};if(m.user)Panel(selected=true){Text(m.text,style=MaterialTheme.typography.bodyLarge)}else RichText(m.text) } }
@Composable fun RichText(text:String) { var code=false;Column(verticalArrangement=Arrangement.spacedBy(6.dp)){text.lines().forEach { line->when{line.startsWith("```")->code=!code;code->Text(line,fontFamily=FontFamily.Monospace,modifier=Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).horizontalScroll(rememberScrollState()).padding(horizontal=8.dp));line.startsWith("#")->Text(line.trimStart('#',' '),style=MaterialTheme.typography.titleLarge);line.startsWith("- ")->Text("•  "+line.drop(2));line.isNotBlank()->Text(line.replace("**",""),style=MaterialTheme.typography.bodyLarge)}}} }
