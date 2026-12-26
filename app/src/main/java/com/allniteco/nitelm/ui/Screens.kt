@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.allniteco.nitelm.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.os.StatFs
import android.os.BatteryManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allniteco.nitelm.core.*
import com.allniteco.nitelm.BuildConfig
import com.allniteco.nitelm.distribution.DownloadPhase
import com.allniteco.nitelm.distribution.FoundRepository
import com.allniteco.nitelm.distribution.HuggingFaceSearch
import com.allniteco.nitelm.distribution.HuggingFaceTransfer
import com.allniteco.nitelm.distribution.ModelArtifact
import com.allniteco.nitelm.distribution.ModelCatalog
import com.allniteco.nitelm.distribution.ModelDownload
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable private fun Page(bottom: Dp = 0.dp, content:@Composable ColumnScope.()->Unit) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = LocalPageTopPadding.current, bottom = bottom).padding(horizontal = 16.dp, vertical = 16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) { content() } }
@Composable private fun LinkRow(title:String,desc:String,icon:ImageVector,onClick:()->Unit) { RowItem(title,desc,icon,onClick=onClick) }
@Composable private fun Empty(title:String,desc:String,icon:ImageVector,action:String?=null,onAction:()->Unit={}) { Panel { Icon(icon,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(32.dp));Text(title,style=MaterialTheme.typography.titleLarge);Text(desc,style=MaterialTheme.typography.bodyMedium);if(action!=null)TextButton(onClick=onAction){Text(action)} } }
@Composable fun HistoryScreen(s:UiState,library:Library,open:(String)->Unit,projects:()->Unit,projectOnly:Boolean,manage:(String)->Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val projectCounts = remember(s.conversations) { s.conversations.groupingBy { it.project }.eachCount().toSortedMap() }
    val selected = filter?.takeIf(projectCounts::containsKey)
    val search = query.trim()
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val items = remember(s.conversations, search, selected) {
        s.conversations.filter { c ->
            (selected == null || c.project == selected) &&
                (c.title.contains(search, true) || c.messages.any { it.text.contains(search, true) })
        }.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAt })
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(top = LocalPageTopPadding.current, bottom = 12.dp)) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = ContinuousRoundedShape(20.dp),
                leadingIcon = { Icon(NiteIcons.Search, null) },
                trailingIcon = if (query.isEmpty()) null else {
                    { ActionIcon(NiteIcons.Close, "Clear conversation search", { query = "" }) }
                },
                placeholder = { Text("Search conversations") }, colors = niteFieldColors())
        }
        if (projectCounts.isNotEmpty()) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected == null, { filter = null }, { Text("All projects") })
                projectCounts.forEach { (name, count) ->
                    FilterChip(selected == name, { filter = name },
                        { Text(if (projectOnly) "$name ($count)" else name) })
                }
            }
        }
        if (projectOnly && selected != null) item("project") { ProjectPanel(library, selected) }
        if(!projectOnly)item{LinkRow("Projects","Conversations with their own files and instructions",NiteIcons.Folder,projects)}
        if(items.isEmpty())item { Empty("No conversations found","Start a new conversation or change the search filter.",NiteIcons.ChatBubbleOutline) }
        itemsIndexed(items, key = { _, conversation -> conversation.id }) { index, conversation ->
            if (search.isEmpty() && (index == 0 || items[index - 1].pinned != conversation.pinned)) {
                Section(if (conversation.pinned) "Pinned" else "Recent")
            }
            val updated = remember(conversation.updatedAt, dateFormat) { dateFormat.format(Date(conversation.updatedAt)) }
            Panel(tiles = true) {
                RowItem(
                    conversation.title,
                    "${conversation.project} · $updated",
                    if (conversation.pinned) NiteIcons.PushPin else NiteIcons.ChatBubbleOutline,
                    trailing = { ActionIcon(NiteIcons.MoreVert, "Manage ${conversation.title}", { manage(conversation.id) }) },
                    onClick = { open(conversation.id) },
                )
            }
        }
    }
}
@Composable fun ManageScreen(s:UiState,vm:NiteViewModel,open:(String?)->Unit) {
    val c = s.active
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var rename by rememberSaveable(c?.id) { mutableStateOf(false) }
    var project by rememberSaveable(c?.id) { mutableStateOf(false) }
    var deletion by rememberSaveable(c?.id) { mutableStateOf(false) }
    var text by rememberSaveable(c?.id) { mutableStateOf("") }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val id = exportId
        exportId = null
        if (uri != null && id != null) scope.launch {
            try {
                val snapshot = vm.state.first { it.ready }.conversations.firstOrNull { it.id == id }
                if (snapshot == null) {
                    vm.notice("The selected conversation is no longer available.")
                    return@launch
                }
                withContext(Dispatchers.IO) { snapshot.exportMarkdown(ctx.contentResolver, uri) }
                vm.notice("Conversation exported")
            } catch (_: IOException) {
                vm.notice("Could not write the conversation. Choose another location and retry.")
            } catch (_: SecurityException) {
                vm.notice("The selected location is unavailable. Choose another location and retry.")
            }
        }
    }
    Page { if(c==null){Empty("No conversation selected","Open a conversation from history.",NiteIcons.ChatBubbleOutline);return@Page}
        Heading(c.title,"${c.messages.size} messages · ${c.project}")
        val related=s.conversations.filter{it.parentId==c.id||it.id==c.parentId|| (c.parentId!=null && it.parentId==c.parentId && it.id!=c.id)}
        Panel { Section("Conversation branches");Note("Original conversation and alternative versions");RowItem(c.title,"Current branch",NiteIcons.AccountTree);related.forEach{r->LinkRow(r.title,"Related branch",NiteIcons.SubdirectoryArrowRight){open(r.id)}};OutlinedButton(onClick={vm.branch(c.id)},enabled=!s.generating){Text("Create branch")} }
        LinkRow("Rename","Change the conversation title",NiteIcons.Edit){text=c.title;rename=true}
        LinkRow("Move to project",c.project,NiteIcons.Folder){text=c.project;project=true}
        LinkRow(if(c.pinned)"Unpin" else "Pin","Keep important conversations accessible",NiteIcons.PushPin){vm.modify(c.id){it.copy(pinned=!it.pinned)}}
        LinkRow(if(c.bookmarked)"Remove bookmark" else "Bookmark","Save for quick access",NiteIcons.BookmarkBorder){vm.modify(c.id){it.copy(bookmarked=!it.bookmarked)}}
        LinkRow("Share conversation", "Send Markdown-formatted text", NiteIcons.Share) { shareConversation(ctx, vm, c) }

        LinkRow("Export Markdown", "Save the full conversation to a file", NiteIcons.Description) {
            exportId = c.id
            export.launch("NiteLM conversation.md")
        }
        LinkRow("Duplicate","Create an independent copy",NiteIcons.ContentCopy){vm.duplicate(c.id)}
        LinkRow("Delete","Remove this conversation from local history",NiteIcons.DeleteOutline){if(!s.generating)deletion=true else vm.notice("Stop generation first.")}
    }
    if((rename||project)&&c!=null) AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest={rename=false;project=false},title={Text(if(rename)"Rename conversation" else "Move to project")},text={OutlinedTextField(text,{text=it},singleLine=true, shape = NiteChrome.fieldShape, colors = niteFieldColors())},confirmButton={TextButton(onClick={vm.modify(c.id){if(rename)it.copy(title=text.trim().take(100))else it.copy(project=text.trim().take(50))};rename=false;project=false},enabled=text.isNotBlank()){Text("Save")}},dismissButton={TextButton(onClick={rename=false;project=false}){Text("Cancel")}})
    if(deletion&&c!=null)AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest={deletion=false},title={Text("Delete conversation?")},text={Text("This removes the saved conversation from NiteLM.")},confirmButton={TextButton(onClick={vm.delete(c.id);deletion=false;open(null)}){Text("Delete")}},dismissButton={TextButton(onClick={deletion=false}){Text("Cancel")}})
}
/** The store's search and place in the list, kept while a model is looked at. */
@Stable
internal class StoreSearch {
    var query by mutableStateOf("")
    var online by mutableStateOf<List<FoundRepository>?>(null)
    val list = LazyListState()
}

@Composable internal fun ModelsScreen(s:UiState,vm:NiteViewModel,store:StoreSearch,details:(ModelArtifact)->Unit,go:(Destination)->Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = remember { device(context) }
    val query = store.query
    val online = store.online
    var searching by remember { mutableStateOf(false) }
    val models = remember(query) { ModelCatalog.filter(query).filter { it.available } }
    // Everything on Hugging Face is only for builds that may run models AllNite Co. has not checked.
    val canSearch = !BuildConfig.PRODUCTION_MODEL_GATE
    fun ask(work: suspend () -> Unit) {
        if (searching) return
        searching = true
        scope.launch {
            try { work() } catch (e: IOException) { vm.notice(e.message ?: "Hugging Face could not be reached") } finally { searching = false }
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp).testTag("model-store-list"),store.list,contentPadding=PaddingValues(top = LocalPageTopPadding.current, bottom = LocalPageBottomPadding.current + 12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item{Heading("AI Model Store","Download a model once, then chat without the internet")}
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { store.query = it; store.online = null },
                modifier = Modifier.fillMaxWidth(),
                shape = ContinuousRoundedShape(20.dp),
                leadingIcon = { Icon(NiteIcons.Search, null) },
                trailingIcon = if (query.isEmpty()) null else {
                    { ActionIcon(NiteIcons.Close, "Clear model search", { store.query = ""; store.online = null }) }
                },
                singleLine = true,
                placeholder = { Text("Search models") }, colors = niteFieldColors())
        }
        item{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton({go(Destination.Installed)},Modifier.weight(1f)){Text("Installed")};OutlinedButton({go(Destination.Downloads)},Modifier.weight(1f)){Text("Downloads")}}}
        if (ModelCatalog.reference in models) {
            item { ModelDownloadPanel(ModelCatalog.reference, s, vm, go) }
        }
        val (checked, others) = (models - ModelCatalog.reference).partition { it.enabled }
        listOf("Checked by AllNite Co." to checked, "Popular models" to others).forEach { (title, group) ->
            if (group.isNotEmpty()) item(title) { Section(title) }
            items(group, key = { it.sha256 }) { model ->
                val installed = s.models.any { it.sha256 == model.sha256 }
                Panel(tiles = true) {
                    RowItem(model.name, "${model.about}\n${model.publisher} · ${gb(model.bytes)} · " +
                        (if (installed) "Installed" else if (ramFits(info, model)) "Fits this phone" else "Needs ${model.recommendedRamGiB} GB of memory"),
                        NiteIcons.Memory, onClick = { details(model) })
                }
            }
        }
        if (models.isEmpty() && online == null) item{Empty("No matching models",if (canSearch) "Search all of Hugging Face below." else "Try a different search.",NiteIcons.Search)}
        if (canSearch) {
            if (query.isNotBlank() && online == null) item("online") {
                LinkRow(if (searching) "Searching…" else "Search Hugging Face for “${query.trim()}”", "Sends only these words to huggingface.co", NiteIcons.Search) {
                    ask { store.online = HuggingFaceSearch.search(query) }
                }
            }
            online?.let { all ->
                item("online-title") { Section("From Hugging Face") }
                if (all.isEmpty()) item("online-none") { Note("Nothing found") }
                items(all, key = { it.id }) { found ->
                    Panel(tiles = true) {
                        RowItem(found.id.substringAfter('/'), "${found.id.substringBefore('/')} · ${"%,d".format(found.downloads)} downloads", NiteIcons.Memory,
                            onClick = { ask { details(HuggingFaceSearch.artifact(found.id)) } })
                    }
                }
            }
        }
        item { LinkRow("Import model", "Select a local GGUF file", NiteIcons.FileOpen) { go(Destination.Import) } }
    }
}
private fun ramFits(info: DeviceInfo, artifact: ModelArtifact) = info.ram >= (artifact.recommendedRamGiB - 0.5) * (1L shl 30)
@Composable
private fun ModelDownloadPanel(model: ModelArtifact, state: UiState, vm: NiteViewModel, go: (Destination) -> Unit) {
    val context = LocalContext.current
    val download by remember(model.sha256) { vm.download(model) }.collectAsStateWithLifecycle(ModelDownload())
    val info = remember(download.phase) { device(context) }
    val remaining = if (download.phase == DownloadPhase.Completed) model.bytes
        else (model.bytes - download.bytes).coerceAtLeast(0)
    val arm64 = Build.SUPPORTED_ABIS.contains("arm64-v8a")
    val hasSpace = HuggingFaceTransfer.checkSpace(info.freeDisk, remaining)
    val installed = state.models.any { it.sha256 == model.sha256 }
    val phase = if (download.phase == DownloadPhase.Completed && !installed) DownloadPhase.Idle else download.phase
    var consent by rememberSaveable { mutableStateOf(false) }
    Panel {
        Text(model.label, style = MaterialTheme.typography.titleMedium)
        Note("${gb(model.bytes)} download · ${model.recommendedRamGiB} GiB RAM recommended · ${model.license}")
        Note(modelFit(info, model, remaining))
        if (installed) {
            TextButton({ go(Destination.Installed) }) { Text("Open installed models") }
        } else {
            val status = when (phase) {
                DownloadPhase.Idle -> null
                DownloadPhase.Queued -> "Queued · waiting for network or retry"
                DownloadPhase.Downloading -> "Downloading"
                DownloadPhase.Verifying -> "Verifying model"
                DownloadPhase.Paused -> "Paused"
                DownloadPhase.Completed -> "Installed"
                DownloadPhase.Failed -> download.message ?: "Download failed"
                DownloadPhase.Discarding -> "Discarding partial download"
            }
            if (status != null) Note(status)
            if (phase != DownloadPhase.Idle && (download.bytes > 0 || phase == DownloadPhase.Downloading)) {
                LinearProgressIndicator(
                    progress = { (download.bytes.toDouble() / model.bytes).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (download.phase == DownloadPhase.Downloading && download.bytesPerSecond > 0) {
                    val rate = String.format(java.util.Locale.ROOT, "%.1f MB/s", download.bytesPerSecond / 1e6)
                    val eta = (remaining + download.bytesPerSecond - 1) / download.bytesPerSecond
                    Note("${gb(download.bytes)} of ${gb(model.bytes)} · $rate · ${eta / 60}m ${eta % 60}s left")
                } else {
                    Note("${gb(download.bytes)} of ${gb(model.bytes)}")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (phase) {
                    DownloadPhase.Queued, DownloadPhase.Downloading, DownloadPhase.Verifying -> {
                        TextButton({ vm.pauseDownload(model) }) { Text("Pause") }
                        TextButton({ vm.cancelDownload(model) }) { Text("Cancel download") }
                    }
                    DownloadPhase.Idle, DownloadPhase.Paused, DownloadPhase.Failed -> {
                        Button({ consent = true }, enabled = state.ready && arm64 && hasSpace) {
                            Text(if (phase == DownloadPhase.Paused || phase == DownloadPhase.Failed && download.bytes > 0) "Resume" else if (phase == DownloadPhase.Failed) "Retry" else "Download")
                        }
                        if (phase != DownloadPhase.Idle && download.bytes > 0) TextButton({ vm.cancelDownload(model) }) { Text("Discard partial") }
                    }
                    DownloadPhase.Completed, DownloadPhase.Discarding -> Unit
                }
            }
        }
    }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Download ${model.label}?") },
        text = { Text("Hugging Face hosts this ${gb(model.bytes)} model. The transfer can use mobile data and continue in the background. Chat runs on this device after installation.") },
        confirmButton = { TextButton({ consent = false; vm.startDownload(model) }) { Text("Download model") } },
        dismissButton = { TextButton({ consent = false }) { Text("Cancel") } },
    )
}

private fun modelFit(info: DeviceInfo, artifact: ModelArtifact, remaining: Long = artifact.bytes): String {
    if (!Build.SUPPORTED_ABIS.contains("arm64-v8a")) return "Requires a 64-bit ARM device"
    if (!HuggingFaceTransfer.checkSpace(info.freeDisk, remaining)) return "Insufficient free storage"
    if (!ramFits(info, artifact)) return "Below recommended total RAM"
    if (info.lowMemory || info.freeRam < artifact.bytes + (512L shl 20)) return "Available RAM is low for activation"
    return "Recommended for this device"
}

@Composable internal fun ModelDetails(artifact: ModelArtifact, s: UiState, vm: NiteViewModel, go: (Destination) -> Unit) {
    val context = LocalContext.current
    Page {
        Heading(artifact.name, artifact.about)
        ModelDownloadPanel(artifact, s, vm, go)
        Panel(tiles = true) {
            RowItem("Made by", artifact.publisher)
            HorizontalDivider()
            RowItem("License", artifact.license)
            HorizontalDivider()
            RowItem("Checked by AllNite Co.", if (artifact.enabled) "Yes, on a phone" else "Not yet. It may be slow or fail to start.")
            HorizontalDivider()
            RowItem("Direct link", artifact.url.substringAfter("https://").replace(artifact.revision, artifact.revision.take(7)), NiteIcons.Share, onClick = {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, artifact.url), "Share link"))
            })
        }
        TextButton({ go(Destination.Models) }) { Text("Back to Model Store") }
    }
}
@Composable fun IntelligenceScreen(s:UiState,vm:NiteViewModel,go:(Destination)->Unit) {
    Page { Heading("Intelligence Control Center","Choose how NiteLM thinks, runs and uses your device.");Mode.entries.forEach { mode ->
        Panel(selected = s.preferences.mode == mode, tiles = true) {
            RowItem(mode.name, mode.description, modeIcon(mode),
                trailing = { RadioButton(s.preferences.mode == mode, onClick = null) },
                onClick = { vm.preferences { it.copy(mode = mode) } })
        }
    };Section("Execution location");RowItem("This device","Local CPU inference",NiteIcons.PhoneAndroid,trailing={Icon(NiteIcons.CheckCircle,null,tint=MaterialTheme.colorScheme.primary)});Section("Configuration");LinkRow("Model Store","Browse model candidates",NiteIcons.Storefront){go(Destination.Models)};LinkRow("Hardware capability","View actual available device resources",NiteIcons.DeveloperBoard){go(Destination.Hardware)};LinkRow("Model recommendations","Device information and candidate models",NiteIcons.DeveloperBoard){go(Destination.Recommend)};LinkRow("Inference configuration","Local context, output, threads and sampling",NiteIcons.Tune){go(Destination.Configuration)};LinkRow("Model benchmarks","Latest local inference timings",NiteIcons.Speed){go(Destination.Benchmarks)};LinkRow("Privacy","Local data controls",NiteIcons.Shield){go(Destination.Privacy)}}
}
private data class DeviceInfo(val ram:Long,val freeRam:Long,val totalDisk:Long,val freeDisk:Long,val battery:Int,val cpu:Int,val lowMemory:Boolean,val charging:Boolean)
private fun device(context:Context):DeviceInfo {val am=context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager;val mem=ActivityManager.MemoryInfo().also{am.getMemoryInfo(it)};val stat=StatFs(context.filesDir.path);val bm=context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager;return DeviceInfo(mem.totalMem,mem.availMem,stat.totalBytes,stat.availableBytes,bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),Runtime.getRuntime().availableProcessors(),mem.lowMemory,bm.isCharging)}
private fun gb(v:Long)=String.format(java.util.Locale.ROOT,"%.2f GB",v/1e9)
@Composable fun ModelUtility(route:Destination,s:UiState,vm:NiteViewModel,go:(Destination)->Unit) {
    val ctx=LocalContext.current;var d by remember{mutableStateOf(device(ctx))};val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->uri?.let(vm::select)}
    Page { when(route){
        Destination.Installed -> {
            var removing by rememberSaveable { mutableStateOf<String?>(null) }
            Heading("Installed Models", "Manage models in private storage.")
            Note(s.runtime.label)
            if (s.runtime == RuntimeState.Loading) TextButton(vm::cancelModelOperation) { Text("Cancel loading") }
            Panel {
                Text("${s.models.size} models · ${gb(s.models.sumOf { it.size })}")
                Note("${gb(d.freeDisk)} free on this device")
            }
            for (model in s.models) Panel(selected = s.model == model) {
                RowItem(model.name, "${model.label} · ${gb(model.size)}", NiteIcons.Memory)
                Note(when {
                    model.referenceArtifact -> "Reference model · checksum verified during activation"
                    ModelCatalog.artifacts.any { it.sha256 == model.sha256 } -> "Model Store file · checksum verified during activation"
                    else -> "User-imported GGUF"
                })
                Row {
                    if (s.model == model) TextButton(vm::unload, enabled = !s.modelBusy && !s.generating) { Text("Unload") }
                    else TextButton({vm.activate(model)}, enabled = !s.modelBusy && !s.generating) { Text("Activate") }
                    TextButton({ removing = model.sha256 }, enabled = !s.modelBusy && !s.generating) { Text("Remove") }
                }
            }
            s.models.firstOrNull { it.sha256 == removing }?.let { model ->
                AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove model?") },
                    text = { Text("Remove the local copy of ${model.name} to free ${gb(model.size)}.") },
                    confirmButton = { TextButton({ vm.remove(model); removing = null },
                        enabled = !s.modelBusy && !s.generating) { Text("Remove") } },
                    dismissButton = { TextButton({ removing = null }) { Text("Cancel") } })
            }
            LinkRow("Import model", "Choose a local GGUF file", NiteIcons.FileOpen) { go(Destination.Import) }
        }
        Destination.Downloads -> {
            Heading("Model Downloads", "Track model transfers and verification.")
            Note("${gb(d.freeDisk)} free on this device")
            // The reference model always shows; the others while they are on their way or paused.
            ModelDownloadPanel(ModelCatalog.reference, s, vm, go)
            val found by vm.found.collectAsStateWithLifecycle()
            (ModelCatalog.artifacts.drop(1) + found).filter { it.available }.forEach { model ->
                key(model.sha256) {
                    val download by remember { vm.download(model) }.collectAsStateWithLifecycle(ModelDownload())
                    if (download.phase != DownloadPhase.Idle && download.phase != DownloadPhase.Completed) ModelDownloadPanel(model, s, vm, go)
                }
            }
        }
        Destination.Hardware,Destination.Recommend->{Heading(if(route==Destination.Hardware)"Your device" else "Model Recommendations","Live device information");Panel{RowItem(Build.MANUFACTURER+" "+Build.MODEL,"Android ${Build.VERSION.RELEASE} · ${Build.SUPPORTED_ABIS.joinToString()}",NiteIcons.PhoneAndroid);RowItem("RAM","${gb(d.freeRam)} available of ${gb(d.ram)}",NiteIcons.Memory);RowItem("CPU","${d.cpu} logical processors available to app",NiteIcons.DeveloperBoard);RowItem("Storage","${gb(d.freeDisk)} free",NiteIcons.Storage);RowItem("Battery",if(d.battery in 0..100)"${d.battery}% · ${if(d.charging) "Charging" else "On battery"}" else "Unavailable",NiteIcons.BatteryStd);RowItem("Memory pressure",if(d.lowMemory)"Low memory reported" else "No low-memory flag",NiteIcons.Info);OutlinedButton({d=device(ctx)}){Text("Refresh")}};if(route==Destination.Recommend){Section("Best for this phone");ModelCatalog.artifacts.filter { it.available && ramFits(d, it) }.sortedWith(compareByDescending<ModelArtifact> { it.enabled }.thenByDescending { it.bytes }).take(6).forEach { artifact -> Panel(selected = artifact.enabled) { Text(artifact.name,style=MaterialTheme.typography.titleLarge); Note(artifact.about); Note("${gb(artifact.bytes)} · ${modelFit(d, artifact)}") } };TextButton({go(Destination.Models)}) { Text("Open Model Store") }}else{RowItem("Thermal state","${thermalLabel(ctx)}",NiteIcons.Thermostat)}}
        Destination.Configuration -> InferenceSettings(s.preferences, vm)

        Destination.Benchmarks -> {
            Heading("Model Benchmarks", "Latest local generation")
            s.loadMs?.let { RowItem("Model activation", "$it ms") }
            val m = s.metrics
            if (m == null) Note("Generate a response to measure this device.")
            else {
                RowItem("Time to first token", m.firstTokenMs?.let { "$it ms" } ?: "No token generated")
                RowItem("Prompt evaluation", "${m.promptTokens} tokens · ${m.evaluationMs} ms")
                RowItem("Generation", "${m.generatedTokens} tokens · ${m.totalMs - m.evaluationMs} ms")
                RowItem("Total duration", "${m.totalMs} ms")
            }
        }
        Destination.Import -> {
            Heading("Import a model", "Choose a chat model in GGUF format from this device.")
            Panel {
                Text(s.selection?.name ?: "No file selected", style = MaterialTheme.typography.titleMedium)
                s.selection?.let { selection ->
                    Note(selection.size?.let(::gb) ?: "File size unavailable")
                    selection.modelName?.let { Note(it) }
                    Note(selection.preflightError ?: "GGUF v3 · ${selection.architecture} · full validation on import")
                }
                OutlinedButton({picker.launch(arrayOf("*/*"))}, enabled = !s.modelBusy && !s.generating) { Text("Choose file") }
            }
            Note(s.runtime.label)
            if (s.modelBusy) {
                val total = s.selection?.size
                if (s.runtime == RuntimeState.Importing && total != null && total > 0) {
                    LinearProgressIndicator(progress = {(s.copiedBytes.toFloat() / total).coerceIn(0f, 1f)}, modifier = Modifier.fillMaxWidth())
                } else if (!s.preferences.reducedMotion) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (s.copiedBytes > 0) Note("${s.copiedBytes} bytes copied")
                TextButton(vm::cancelModelOperation) { Text("Cancel import") }
            } else {
                Button(vm::importModel, enabled = s.selection != null && s.selection.preflightError == null && !s.generating) { Text("Import model") }
            }
            TextButton({go(Destination.Installed)}) { Text("Installed models") }
        }
        else->Unit
    }}
}
@Composable
private fun InferenceSettings(p: Preferences, vm: NiteViewModel) {
    Heading("Inference Configuration", "Requested limits adapt to available memory, heat and Battery Saver.")
    if (p.mode == Mode.Lite) Note(p.mode.description)
    SettingSlider("Context length", p.context.toFloat(), 512f..8192f, 14, "${p.context} tokens") { value ->
        vm.preferences { it.copy(context = value.toInt(), outputTokens = minOf(it.outputTokens, value.toInt() - 1)) }
    }
    SettingSlider("Maximum output", p.outputTokens.toFloat(), 32f..minOf(2048f, p.context - 1f), 0, "${p.outputTokens} tokens") {
        vm.preferences { current -> current.copy(outputTokens = it.toInt()) }
    }
    SettingSlider("CPU threads", p.threads.toFloat(), 1f..4f, 2, "${p.threads}") {
        vm.preferences { current -> current.copy(threads = it.toInt()) }
    }
    SettingSlider("Temperature", p.temperature, 0f..2f, 19,
        String.format(java.util.Locale.ROOT, "%.2f", p.temperature)) {
        vm.preferences { current -> current.copy(temperature = it) }
    }
    if (p.temperature > 0f) {
        SettingSlider("Top-p", p.topP, 0.1f..1f, 17, String.format(java.util.Locale.ROOT, "%.2f", p.topP)) {
            vm.preferences { current -> current.copy(topP = it) }
        }
        SettingSlider("Top-k", p.topK.toFloat(), 1f..100f, 98, "${p.topK}") {
            vm.preferences { current -> current.copy(topK = it.toInt()) }
        }
        SettingSlider("Presence penalty", p.presencePenalty, 0f..2f, 19,
            String.format(java.util.Locale.ROOT, "%.2f", p.presencePenalty)) {
            vm.preferences { current -> current.copy(presencePenalty = it) }
        }
        OutlinedTextField(
            if (p.seed == -1) "" else p.seed.toString(),
            { value -> if (value.isBlank() || value.toIntOrNull() != null) vm.preferences { it.copy(seed = value.toIntOrNull() ?: -1) } },
            label = { Text("Seed (blank for random)") }, singleLine = true, shape = NiteChrome.fieldShape, colors = niteFieldColors())
    } else Note("Temperature 0 selects the highest-scoring token. Sampling controls are inactive.")
    OutlinedButton({
        vm.preferences { it.copy(context = 2048, temperature = 1f, topP = 1f, threads = defaultInferenceThreads(),
            outputTokens = 512, topK = 20, seed = -1, presencePenalty = 2f) }
    }) { Text("Restore defaults") }
}

@Composable private fun SettingSlider(name:String,value:Float,range:ClosedFloatingPointRange<Float>,steps:Int,label:String,change:(Float)->Unit){Panel{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(name,style=MaterialTheme.typography.titleMedium);Text(label)};Slider(value=value,onValueChange=change,valueRange=range,steps=steps)}}

private data class SettingsLink(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val destination: Destination,
)

@Composable
private fun SettingsIndex(s: UiState, vm: NiteViewModel, go: (Destination) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val groups = remember(s.preferences.theme, s.tint) {
        listOf(
            "Your NiteLM" to listOf(
                SettingsLink("Personalization", "Local profile and response preferences", NiteIcons.PersonOutline, Destination.Personalization),
                SettingsLink("Appearance", "${s.preferences.theme.name} · ${Tint.named(s.tint).name} colour", NiteIcons.Palette, Destination.Appearance),
                SettingsLink("Language & accessibility", "Display and text preferences", NiteIcons.Language, Destination.Accessibility),
            ),
            "On-device intelligence" to listOf(
                SettingsLink("Intelligence", "Modes, hardware and inference settings", NiteIcons.DeveloperBoard, Destination.Intelligence),
                SettingsLink("Model Store", "Browse and import GGUF models", NiteIcons.Storefront, Destination.Models),
            ),
            "Data & support" to listOf(
                SettingsLink("Privacy Center", "Control your data", NiteIcons.Shield, Destination.Privacy),
                SettingsLink("Storage management", "Local data and capacity", NiteIcons.Storage, Destination.Storage),
                SettingsLink("About NiteLM", "Version, credits and dependencies", NiteIcons.Info, Destination.About),
            ),
        )
    }
    val search = query.trim()
    val results = remember(groups, search) {
        groups.map { (title, links) ->
            title to links.filter { title.contains(search, true) || it.title.contains(search, true) || it.description.contains(search, true) }
        }.filter { it.second.isNotEmpty() }
    }
    // Reference: settings search floats at the bottom over the list, which fades out behind it.
    Box(Modifier.fillMaxSize()) {
        Page(bottom = 80.dp) {
            if (search.isEmpty() && s.ready) LegacyRecoveryPanel(vm::notice)
            if (results.isEmpty()) Note("No matching settings")
            results.forEach { (title, links) ->
                Section(title)
                Panel(tiles = true) {
                    links.forEachIndexed { index, link ->
                        if (index != 0) HorizontalDivider()
                        LinkRow(link.title, link.description, link.icon) { go(link.destination) }
                    }
                }
            }
        }
        SettingsSearchBar(query, { query = it }, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun SettingsSearchBar(query: String, onQuery: (String) -> Unit, modifier: Modifier) {
    val background = MaterialTheme.colorScheme.background
    val colors = niteFieldColors()
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth()
            .drawBehind { drawRect(Brush.verticalGradient(listOf(Color.Transparent, background), endY = 40.dp.toPx())) }
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
    ) {
        BasicTextField(
            query, onQuery, Modifier.fillMaxWidth().heightIn(min = 48.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            interactionSource = interaction,
        ) { field ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = query, innerTextField = field, enabled = true, singleLine = true,
                visualTransformation = VisualTransformation.None, interactionSource = interaction,
                placeholder = { Text("Search settings") },
                leadingIcon = { Icon(NiteIcons.Search, null) },
                trailingIcon = if (query.isEmpty()) null else {
                    { ActionIcon(NiteIcons.Close, "Clear settings search", { onQuery("") }) }
                },
                colors = colors,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                container = { OutlinedTextFieldDefaults.Container(true, false, interaction, colors = colors, shape = NiteChrome.capsule) },
            )
        }
    }
}

@Composable fun SettingsScreen(route:Destination,s:UiState,vm:NiteViewModel,go:(Destination)->Unit) {
    if (route == Destination.Settings) { SettingsIndex(s, vm, go); return }
    val ctx=LocalContext.current;var clear by remember{mutableStateOf(false)}
    Page { when(route){
        Destination.Settings -> Unit
        Destination.Personalization -> {
            var name by rememberSaveable { mutableStateOf(s.preferences.localName) }
            var instructions by rememberSaveable { mutableStateOf(s.preferences.customInstructions) }
            Section("Local profile")
            OutlinedTextField(name, { name = it.take(48) }, Modifier.fillMaxWidth(),
                label = { Text("Display name") }, singleLine = true, shape = NiteChrome.fieldShape, colors = niteFieldColors())
            MemorySection(vm.library)
            PromptSection(vm.library)
            Section("Response preferences")
            OutlinedTextField(instructions, { instructions = it.take(600) }, Modifier.fillMaxWidth(),
                label = { Text("Custom instructions") }, minLines = 3, maxLines = 6,
                supportingText = { Text("Included in new local requests. ${instructions.length}/600") }, shape = NiteChrome.fieldShape, colors = niteFieldColors())
            Button(onClick = { vm.preferences { it.copy(localName = name.trim(), customInstructions = instructions.trim()) } },
                enabled = name.trim() != s.preferences.localName || instructions.trim() != s.preferences.customInstructions) {
                Text("Save personalization")
            }
            RowItem("Use earlier messages", "Include earlier turns from the current chat in local requests",
                NiteIcons.History, trailing = {
                    Switch(s.preferences.useChatContext, { enabled -> vm.preferences { it.copy(useChatContext = enabled) } })
                })
        }
        Destination.Appearance -> {
            Section("Display mode")
            Panel(tiles = true) {
                ThemeChoice.entries.forEachIndexed { index, theme ->
                    if (index != 0) HorizontalDivider()
                    val select = { vm.preferences { it.copy(theme = theme) } }
                    RowItem(
                        theme.name,
                        when (theme) {
                            ThemeChoice.System -> "Follows your phone's light or dark setting"
                            ThemeChoice.Light -> "White background"
                            ThemeChoice.Dark -> "Pure black surfaces"
                        },
                        NiteIcons.Palette,
                        trailing = { RadioButton(s.preferences.theme == theme, onClick = null) },
                        onClick = select,
                    )
                }
            }
            Section("Colour")
            TintPicker(s, vm)
            Section("Motion")
            Panel(tiles = true) {
                RowItem("Reduced motion", "Disable optional animation", NiteIcons.MotionPhotosOff,
                    trailing = { Switch(s.preferences.reducedMotion, { value -> vm.preferences { it.copy(reducedMotion = value) } }) })
            }
        }
        Destination.Accessibility->{Heading("Language & Accessibility","Readable, comfortable interaction.");RowItem("Language","English",NiteIcons.Language);SettingSlider("Text size",s.preferences.textScale,.85f..1.4f,10,"${(s.preferences.textScale*100).toInt()}%"){v->vm.preferences{it.copy(textScale=v)}};RowItem("Reduced motion","Saved accessibility preference",NiteIcons.MotionPhotosOff,trailing={Switch(s.preferences.reducedMotion,{v->vm.preferences{it.copy(reducedMotion=v)}})});Note("Android system font scaling is respected. Icon actions have accessibility labels.")}
        Destination.Privacy -> {
            var policy by rememberSaveable { mutableStateOf(false) }
            var licenses by rememberSaveable { mutableStateOf(false) }
            Heading("Privacy Center", "Your intelligence. Your data. Your control.")
            Panel(selected = true) {
                RowItem("On-device inference", "Model downloads contact Hugging Face. Chat runs locally.", NiteIcons.Shield)
                Note("Conversations are saved in app-private storage. Android cloud backup is disabled.")
            }
            RowItem("Telemetry and advertising", "Not included", NiteIcons.VisibilityOff)
            LinkRow("Privacy policy", "Read the policy on this device", NiteIcons.Shield) { policy = !policy }
            if (policy) {
                val text = remember { ctx.assets.open("privacy-policy.txt").bufferedReader().use { it.readText() } }
                Note(text)
                if (BuildConfig.PRIVACY_URL.isNotEmpty()) TextButton(onClick = {
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, BuildConfig.PRIVACY_URL.toUri()))
                    } catch (_: android.content.ActivityNotFoundException) {
                        vm.notice("No browser is available on this device.")
                    }
                }) { Text("Open public privacy policy") }
            }
            LinkRow("Third-party notices", "Model and native library attribution", NiteIcons.Layers) { licenses = !licenses }
            if (licenses) {
                val text = remember { ctx.assets.open("licenses/ATTRIBUTION.txt").bufferedReader().use { it.readText() } }
                Note(text)
            }
            LinkRow("Manage local data", "Review and delete saved conversations", NiteIcons.Storage) { go(Destination.Storage) }
        }
        Destination.Storage->{val d=remember{device(ctx)};Heading("Storage Management","Manage local conversation data.");Panel{Text(gb(d.freeDisk),style=MaterialTheme.typography.headlineLarge);Note("Free of ${gb(d.totalDisk)} device filesystem capacity")};RowItem("Conversations","${s.conversations.size} saved conversations",NiteIcons.ChatBubbleOutline);LinkRow("Installed models","${s.models.size} · ${gb(s.models.sumOf { it.size })}",NiteIcons.Layers){go(Destination.Installed)};if(s.storageError){Note("Saved conversations are unreadable. The original file was preserved.");TextButton(vm::retryRead){Text("Reload saved data")}};if(s.saveFailed){Note("Changes have not been saved. Free some storage and retry.");TextButton(vm::retrySave){Text("Retry save")}};OutlinedButton(onClick={clear=true},enabled=!s.generating && s.conversations.isNotEmpty()){Text("Delete all conversations")};Note("Deletion removes local records; this is not secure physical erasure.")}
        Destination.About -> {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Mark(92.dp)
                Text("NiteLM", Modifier.padding(top = 10.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Panel(tiles = true) {
                RowItem("AllNite Co.", "The company behind NiteLM", NiteIcons.Storefront)
                HorizontalDivider()
                RowItem("MD. Mehedi Hasan", "Built NiteLM. A developer for fun.", NiteIcons.PersonOutline)
            }
            Note("Chats run on your phone with llama.cpp and independently published model weights. No analytics or advertisements.")
            Section("Dependencies")
            Panel(tiles = true) {
                listOf("AndroidX / Jetpack Compose", "Kotlin and Kotlin coroutines", "Material 3").forEachIndexed { index, name ->
                    if (index != 0) HorizontalDivider()
                    RowItem(name, icon = NiteIcons.Description)
                }
            }
        }
        else->Unit
    }}
    if(clear)AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest={clear=false},title={Text("Delete all conversations?")},text={Text("All saved conversation records will be removed from this application.")},confirmButton={TextButton({vm.clear();clear=false}){Text("Delete all")}},dismissButton={TextButton({clear=false}){Text("Cancel")}})
}
private fun thermalLabel(context: Context): String {
    if (Build.VERSION.SDK_INT < 29) return "Unavailable"
    val power = context.getSystemService(android.os.PowerManager::class.java)
    return when (power.currentThermalStatus) {
        0 -> "Normal"
        1 -> "Light"
        2 -> "Moderate"
        3 -> "Severe"
        4 -> "Critical"
        5 -> "Emergency"
        6 -> "Shutdown"
        else -> "Unavailable"
    }
}

/** Settings → Appearance → Colour: a moving preview of Live in the chosen colour, and one swatch per colour. */
@Composable
private fun TintPicker(s: UiState, vm: NiteViewModel) {
    val selected = Tint.named(s.tint)
    val motion = remember { LiveMotion() }
    RunSmoke(motion, { LiveMood.Listening }, Unit, LocalReducedMotion.current) { 0f to 0f }
    Panel(tiles = true) {
        Box(Modifier.fillMaxWidth().height(176.dp).background(StageBlack), contentAlignment = Alignment.Center) { LiveOrb(Modifier.size(212.dp), selected, motion) }
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 6.dp, vertical = 12.dp)) {
            Tint.entries.forEach { tint -> Swatch(tint, tint == selected) { vm.setTint(tint.name) } }
        }
    }
    Note("Colours NiteLM Live, buttons and switches.")
}

@Composable
private fun RowScope.Swatch(tint: Tint, on: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) .93f else 1f,
        androidx.compose.animation.core.spring(.7f, androidx.compose.animation.core.Spring.StiffnessMedium), label = "swatch press")
    Column(Modifier.weight(1f).heightIn(min = 48.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        .selectable(on, interactionSource = press, indication = null, role = Role.RadioButton, onClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(44.dp).border(2.dp, if (on) colors.onSurface else Color.Transparent, CircleShape).padding(5.dp)
            .clip(CircleShape).background(tint.glow))
        Text(tint.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (on) colors.onSurface else colors.onSurfaceVariant)
    }
}
