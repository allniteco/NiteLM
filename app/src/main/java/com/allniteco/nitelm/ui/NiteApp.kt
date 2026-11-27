@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.allniteco.nitelm.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.allniteco.nitelm.core.*

@Composable fun NiteApp(s:UiState,vm:NiteViewModel) = NiteTheme(s.preferences) {
    var routeName by rememberSaveable { mutableStateOf(Destination.Chat.name) }
    var stack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var modelId by rememberSaveable { mutableStateOf(CandidateCatalog.models.first().id) }
    var modeSheet by rememberSaveable { mutableStateOf(false) }
    var toolsSheet by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var attachment by rememberSaveable { mutableStateOf<String?>(null) }
    val route=Destination.valueOf(routeName)
    fun go(d:Destination) { if(d!=route) { stack=ArrayList(stack+routeName); routeName=d.name } }
    fun back() { if(stack.isNotEmpty()) { routeName=stack.last(); stack=ArrayList(stack.dropLast(1)) } else routeName=Destination.Chat.name }
    fun chat(id:String?) { if(s.generating && id!=s.activeId) {vm.notice("Stop generation before changing conversations."); return}; vm.open(id); routeName=Destination.Chat.name;stack=arrayListOf();draft="";attachment=null }
    BackHandler(route!=Destination.Chat || stack.isNotEmpty()) { back() }
    val ctx=LocalContext.current
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) { attachment=uri.lastPathSegment?.substringAfterLast('/') ?: "Selected file"; vm.notice("Attachment selected. File analysis is unavailable in this release.") } }
    val snack=remember { SnackbarHostState() }
    LaunchedEffect(s.notice) { s.notice?.let { snack.showSnackbar(it);vm.notice(null) } }
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
        Scaffold(containerColor=MaterialTheme.colorScheme.background,contentWindowInsets=WindowInsets.safeDrawing,snackbarHost={SnackbarHost(snack)},topBar={
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=12.dp,vertical=4.dp).heightIn(min=60.dp),verticalAlignment=Alignment.CenterVertically) {
                if(route!=Destination.Chat) ActionIcon(Icons.AutoMirrored.Outlined.ArrowBack,"Back",{back()})
                if(route==Destination.Chat) { Mark(42.dp); Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)){Text("NiteLM",style=MaterialTheme.typography.headlineLarge);Note("by AllNite Co.")} }
                else Text(route.label,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                if(route==Destination.Chat) { ActionIcon(Icons.Outlined.History,"Conversation history",{go(Destination.History)}); ActionIcon(Icons.Outlined.Add,"New conversation",{chat(null)},!s.generating); ActionIcon(Icons.Outlined.Settings,"Settings",{go(Destination.Settings)}) }
                else if(route==Destination.Focus) ActionIcon(Icons.Outlined.MoreVert,"Manage conversation",{go(Destination.Branches)})
            }
        },bottomBar={ if(route==Destination.Chat || route==Destination.Focus) Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal=12.dp,vertical=8.dp)) {
            if(attachment!=null) RowItem(attachment!!,"Attachment preview only",Icons.Outlined.AttachFile,trailing={ActionIcon(Icons.Outlined.Close,"Remove attachment",{attachment=null})})
            Composer(draft,{draft=it},s.generating,{toolsSheet=true},{picker.launch(arrayOf("*/*"))},{go(Destination.Voice)},{ if(s.generating) vm.stop() else if(draft.isNotBlank()){if(vm.send(draft))draft=""} },s.ready && !s.storageError && s.model != null && !s.modelBusy)
        } }) { inset ->
            Box(Modifier.fillMaxSize().padding(inset)) {
                if(!s.ready) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                else when(route) {
                    Destination.Chat,Destination.Focus -> ChatScreen(s,vm,route==Destination.Focus,{modeSheet=true},{go(it)},{draft=it})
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
        if(modeSheet) ModalBottomSheet(onDismissRequest={modeSheet=false}) { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) { Heading("Intelligence Mode","The local CPU runtime uses Inference Configuration. Mode preferences are saved for future runtimes."); Mode.entries.forEach { m-> RowItem(m.name,m.description,modeIcon(m),trailing={RadioButton(s.preferences.mode==m,onClick={vm.preferences{it.copy(mode=m)};modeSheet=false})},onClick={vm.preferences{it.copy(mode=m)};modeSheet=false}) }; RowItem("Model Store","Browse candidate models",Icons.Outlined.Storefront,onClick={modeSheet=false;go(Destination.Models)});Spacer(Modifier.height(16.dp)) } }
        if(toolsSheet) ModalBottomSheet(onDismissRequest={toolsSheet=false}) { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { Heading("Attachments & tools","Available actions and future capabilities"); val items=listOf("Attach file" to Icons.Outlined.AttachFile,"Knowledge" to Icons.Outlined.Description,"Voice" to Icons.Outlined.Mic,"Vision" to Icons.Outlined.CameraAlt,"Research" to Icons.Outlined.Science,"Model Store" to Icons.Outlined.Storefront,"Intelligence" to Icons.Outlined.Tune,"Settings" to Icons.Outlined.Settings); items.chunked(2).forEach { pair->Row(Modifier.fillMaxWidth()){pair.forEach { (name,icon)->Box(Modifier.weight(1f)){RowItem(name,icon=icon,onClick={toolsSheet=false;when(name){"Attach file"->picker.launch(arrayOf("*/*"));"Knowledge"->go(Destination.Knowledge);"Voice"->go(Destination.Voice);"Vision"->go(Destination.Vision);"Research"->go(Destination.Research);"Model Store"->go(Destination.Models);"Intelligence"->go(Destination.Intelligence);else->go(Destination.Settings)}})}}} };Spacer(Modifier.height(20.dp)) } }
    }
}
fun modeIcon(m:Mode):ImageVector=when(m){Mode.Adaptive->Icons.Outlined.Tune;Mode.Lite->Icons.Outlined.Bolt;Mode.Standard->Icons.Outlined.Layers;Mode.Advanced->Icons.Outlined.AutoAwesome;Mode.Expert->Icons.Outlined.Build;Mode.Ultra->Icons.Outlined.Memory}
@Composable fun Composer(draft:String,onDraft:(String)->Unit,generating:Boolean,onTools:()->Unit,onAttach:()->Unit,onVoice:()->Unit,onSend:()->Unit,ready:Boolean) {
    Surface(shape=ContinuousRoundedShape(26.dp),color=MaterialTheme.colorScheme.surface,shadowElevation=2.dp,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(9.dp)) {
            TextField(value=draft,onValueChange=onDraft,modifier=Modifier.fillMaxWidth(),placeholder={Text("Ask NiteLM")},maxLines=5,shape=ContinuousRoundedShape(18.dp),colors=TextFieldDefaults.colors(focusedContainerColor=MaterialTheme.colorScheme.surfaceVariant,unfocusedContainerColor=MaterialTheme.colorScheme.surfaceVariant,focusedIndicatorColor=androidx.compose.ui.graphics.Color.Transparent,unfocusedIndicatorColor=androidx.compose.ui.graphics.Color.Transparent))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) { ActionIcon(Icons.Outlined.AttachFile,"Attach file",onAttach);ActionIcon(Icons.Outlined.GridView,"Tools",onTools);Spacer(Modifier.weight(1f));ActionIcon(Icons.Outlined.Mic,"Voice",onVoice); FilledIconButton(onClick=onSend,enabled=generating || (ready && draft.isNotBlank()),modifier=Modifier.size(48.dp)){Icon(if(generating) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.Send,if(generating) "Stop generation" else "Send")} }
        }
    }
}
@Composable fun ChatScreen(s:UiState,vm:NiteViewModel,focus:Boolean,onMode:()->Unit,go:(Destination)->Unit,setDraft:(String)->Unit) {
    val active=s.active;val list=rememberLazyListState();val clip=LocalClipboardManager.current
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
        if(!focus) Panel(selected=true) { RowItem("${s.preferences.mode.name} · Local first",s.model?.let { "${it.name} · ${s.runtime.label}" } ?: s.runtime.label,modeIcon(s.preferences.mode),trailing={Icon(Icons.Outlined.ExpandMore,"Choose mode")},onClick=onMode) }
        if(s.model==null && active?.messages?.isNotEmpty()==true) {
            TextButton(onClick={go(if(s.models.isEmpty()) Destination.Import else Destination.Installed)}) {
                Text(if(s.models.isEmpty()) "Import model" else "Activate model")
            }
        }
        if(active==null || active.messages.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.height(8.dp));Mark(108.dp);Text("What would you like to explore?",style=MaterialTheme.typography.headlineMedium,textAlign=androidx.compose.ui.text.style.TextAlign.Center); Text("Your intelligence. Your hardware. Your data. Your control.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                listOf(Triple("Be more productive","Plan, organize, and get things done",Icons.Outlined.AutoAwesome),Triple("Understand anything","Explain, summarize, or go deeper",Icons.Outlined.Description),Triple("Build and create","Code, write, design, and more",Icons.Outlined.Code),Triple("Make it yours","Tune intelligence to your work and style",Icons.Outlined.Tune)).forEachIndexed { i,t->Panel { RowItem(t.first,t.second,t.third,trailing={Icon(Icons.Outlined.ChevronRight,null)},onClick={if(i==3)go(Destination.Intelligence)else setDraft(listOf("Help me plan ","Explain ","Help me create ")[i])}) } }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){Icon(Icons.Outlined.Info,null,tint=MaterialTheme.colorScheme.primary);Note(s.model?.label ?: s.runtime.label)}; TextButton(onClick={go(Destination.Models)}){Text("Explore models")}; if(s.model==null) TextButton(onClick={go(if(s.models.isEmpty()) Destination.Import else Destination.Installed)}){Text(if(s.models.isEmpty()) "Import model" else "Activate model")}
            }
        } else LazyColumn(Modifier.weight(1f),state=list,contentPadding=PaddingValues(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            items(active.messages,key={it.id}) { m-> MessageView(m); if(!m.user) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){ActionIcon(Icons.Outlined.ContentCopy,"Copy response",{clip.setText(AnnotatedString(m.text))});ActionIcon(Icons.Outlined.Refresh,"Regenerate",{vm.regenerate()},!s.generating && !s.modelBusy && s.model != null && active.messages.lastOrNull()?.id==m.id);ActionIcon(Icons.Outlined.BookmarkBorder,"Bookmark conversation",{vm.modify(active.id){it.copy(bookmarked=!it.bookmarked)}});ActionIcon(Icons.Outlined.MoreVert,"Conversation options",{go(Destination.Branches)})} }
            if(s.generating) item("stream") { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){Mark(32.dp);Text(s.runtime.label,style=MaterialTheme.typography.titleSmall);Spacer(Modifier.weight(1f));TextButton(onClick={vm.stop()}){Text("Stop")}};if(!s.preferences.reducedMotion) LinearProgressIndicator(Modifier.fillMaxWidth());RichText(s.streaming) }
            item("actions"){Row{TextButton(onClick={go(Destination.Branches)}){Text("Manage conversation")};if(!focus)TextButton(onClick={go(Destination.Focus)}){Text("Focus")}}}
        }
    }
}
@Composable fun MessageView(m:Message) { Column(verticalArrangement=Arrangement.spacedBy(6.dp)) { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){if(m.user) Icon(Icons.Outlined.Person,null,tint=MaterialTheme.colorScheme.primary) else Mark(28.dp);Text(if(m.user)"You" else if(m.demo)"NiteLM · scripted preview" else "NiteLM",style=MaterialTheme.typography.titleMedium)};if(m.user)Panel(selected=true){Text(m.text,style=MaterialTheme.typography.bodyLarge)}else RichText(m.text) } }
@Composable fun RichText(text:String) { var code=false;Column(verticalArrangement=Arrangement.spacedBy(6.dp)){text.lines().forEach { line->when{line.startsWith("```")->code=!code;code->Text(line,fontFamily=FontFamily.Monospace,modifier=Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).horizontalScroll(rememberScrollState()).padding(horizontal=8.dp));line.startsWith("#")->Text(line.trimStart('#',' '),style=MaterialTheme.typography.titleLarge);line.startsWith("- ")->Text("•  "+line.drop(2));line.isNotBlank()->Text(line.replace("**",""),style=MaterialTheme.typography.bodyLarge)}}} }
