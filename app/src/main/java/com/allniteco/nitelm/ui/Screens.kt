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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.allniteco.nitelm.distribution.HuggingFaceTransfer
import com.allniteco.nitelm.distribution.ModelArtifact
import com.allniteco.nitelm.distribution.ModelCatalog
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
@Composable fun HistoryScreen(s:UiState,open:(String)->Unit,projects:()->Unit,projectOnly:Boolean,manage:(String)->Unit) {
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
        if(!projectOnly)item{LinkRow("Projects","Organize your conversations",NiteIcons.Folder,projects)}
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
@Composable fun ModelsScreen(s:UiState,vm:NiteViewModel,details:(String)->Unit,go:(Destination)->Unit) {
    var query by rememberSaveable{mutableStateOf("")}
    val models=CandidateCatalog.filter(query.trim(),"All")
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp).testTag("model-store-list"),contentPadding=PaddingValues(top = LocalPageTopPadding.current, bottom = LocalPageBottomPadding.current + 12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item{Heading("AI Model Store","Download or import models for offline text chat")}
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                shape = ContinuousRoundedShape(20.dp),
                leadingIcon = { Icon(NiteIcons.Search, null) },
                trailingIcon = if (query.isEmpty()) null else {
                    { ActionIcon(NiteIcons.Close, "Clear model search", { query = "" }) }
                },
                singleLine = true,
                placeholder = { Text("Search models") }, colors = niteFieldColors())
        }
        item {
            LinkRow("Import model", "Select a local GGUF file", NiteIcons.FileOpen) { go(Destination.Import) }
        }
        item{Panel(selected=true){Text("Your hardware. Your intelligence.",style=MaterialTheme.typography.titleMedium);Note("Qwen3.5-0.8B Q4_K_M is the reference artifact for local CPU inference. Other candidates are listed for future evaluation.");TextButton(onClick={go(Destination.Recommend)}){Text("Model recommendations")}}}
        item{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton({go(Destination.Installed)},Modifier.weight(1f)){Text("Installed")};OutlinedButton({go(Destination.Downloads)},Modifier.weight(1f)){Text("Downloads")}}}
        if (models.any { it.parameters == ModelCatalog.reference.parameters }) {
            item { ModelDownloadPanel(s, vm, go) }
        }
        item{Section("Qwen3.5 model information")}
        if(models.isEmpty())item{Empty("No matching models","Try a different search.",NiteIcons.Search)}
        items(models, key = { it.id }) { model ->
            Panel(tiles = true) {
                RowItem(model.name, "${model.publisher} · ${model.parameters} parameters",
                    NiteIcons.Memory,
                    onClick = { details(model.id) })
            }
        }
    }
}
@Composable
private fun ModelDownloadPanel(state: UiState, vm: NiteViewModel, go: (Destination) -> Unit) {
    val context = LocalContext.current
    val model = ModelCatalog.reference
    val download by vm.download.collectAsStateWithLifecycle()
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
                        TextButton(vm::pauseDownload) { Text("Pause") }
                        TextButton(vm::cancelDownload) { Text("Cancel download") }
                    }
                    DownloadPhase.Idle, DownloadPhase.Paused, DownloadPhase.Failed -> {
                        Button({ consent = true }, enabled = state.ready && arm64 && hasSpace) {
                            Text(if (phase == DownloadPhase.Paused || phase == DownloadPhase.Failed && download.bytes > 0) "Resume" else if (phase == DownloadPhase.Failed) "Retry" else "Download")
                        }
                        if (phase != DownloadPhase.Idle && download.bytes > 0) TextButton(vm::cancelDownload) { Text("Discard partial") }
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
        confirmButton = { TextButton({ consent = false; vm.downloadModel() }) { Text("Download model") } },
        dismissButton = { TextButton({ consent = false }) { Text("Cancel") } },
    )
}

private fun modelFit(info: DeviceInfo, artifact: ModelArtifact, remaining: Long = artifact.bytes): String {
    if (!Build.SUPPORTED_ABIS.contains("arm64-v8a")) return "Requires a 64-bit ARM device"
    if (!HuggingFaceTransfer.checkSpace(info.freeDisk, remaining)) return "Insufficient free storage"
    if (info.ram < (artifact.recommendedRamGiB - 0.5) * (1L shl 30)) return "Below recommended total RAM"
    if (info.lowMemory || info.freeRam < artifact.bytes + (512L shl 20)) return "Available RAM is low for activation"
    return "Recommended for this device"
}

@Composable fun ModelDetails(model: ModelCandidate, go: (Destination) -> Unit) {
    val artifact = ModelCatalog.artifacts.first { it.parameters == model.parameters }
    Page {
        Heading(artifact.label, "Qwen · Unsloth quantization")
        Panel {
            RowItem("File size", gb(artifact.bytes))
            RowItem("Recommended RAM", "${artifact.recommendedRamGiB} GiB")
            RowItem("License", artifact.license)
            Note(if (artifact.enabled) "ARM64 CPU text chat works offline after installation." else "Device validation pending")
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
                Note(if (model.referenceArtifact) "Reference model · checksum verified during activation" else "User-imported GGUF")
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
            ModelDownloadPanel(s, vm, go)
        }
        Destination.Hardware,Destination.Recommend->{Heading(if(route==Destination.Hardware)"Your device" else "Model Recommendations","Live device information");Panel{RowItem(Build.MANUFACTURER+" "+Build.MODEL,"Android ${Build.VERSION.RELEASE} · ${Build.SUPPORTED_ABIS.joinToString()}",NiteIcons.PhoneAndroid);RowItem("RAM","${gb(d.freeRam)} available of ${gb(d.ram)}",NiteIcons.Memory);RowItem("CPU","${d.cpu} logical processors available to app",NiteIcons.DeveloperBoard);RowItem("Storage","${gb(d.freeDisk)} free",NiteIcons.Storage);RowItem("Battery",if(d.battery in 0..100)"${d.battery}% · ${if(d.charging) "Charging" else "On battery"}" else "Unavailable",NiteIcons.BatteryStd);RowItem("Memory pressure",if(d.lowMemory)"Low memory reported" else "No low-memory flag",NiteIcons.Info);OutlinedButton({d=device(ctx)}){Text("Refresh")}};if(route==Destination.Recommend){Section("Qwen3.5 Q4_K_M");ModelCatalog.artifacts.forEach { artifact -> Panel(selected = artifact.enabled) { Text(artifact.label,style=MaterialTheme.typography.titleLarge); Note("${gb(artifact.bytes)} · ${artifact.recommendedRamGiB} GiB RAM recommended"); Note(if (artifact.enabled) modelFit(d, artifact) else "Device validation pending"); if (artifact.enabled) TextButton({go(Destination.Models)}) { Text("Open Model Store") } } }}else{RowItem("Thermal state","${thermalLabel(ctx)}",NiteIcons.Thermostat)}}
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
            Heading("Import a model", "Choose a Qwen3.5 GGUF file from this device.")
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
    val groups = remember(s.preferences.theme, s.companion) {
        listOf(
            "Your NiteLM" to listOf(
                SettingsLink("Personalization", "Local profile and response preferences", NiteIcons.PersonOutline, Destination.Personalization),
                SettingsLink("Appearance", s.preferences.theme.name, NiteIcons.Palette, Destination.Appearance),
                SettingsLink("Voice Companion", s.companion, NiteIcons.Voice, Destination.Companion),
                SettingsLink("Language & accessibility", "Display and text preferences", NiteIcons.Language, Destination.Accessibility),
            ),
            "On-device intelligence" to listOf(
                SettingsLink("Intelligence", "Modes, hardware and inference settings", NiteIcons.DeveloperBoard, Destination.Intelligence),
                SettingsLink("Model Store", "Browse and import GGUF models", NiteIcons.Storefront, Destination.Models),
            ),
            "Data & support" to listOf(
                SettingsLink("Privacy Center", "Control your data", NiteIcons.Shield, Destination.Privacy),
                SettingsLink("Storage management", "Local data and capacity", NiteIcons.Storage, Destination.Storage),
                SettingsLink("About NiteLM", "Version and dependencies", NiteIcons.Info, Destination.About),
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
            Section("Motion")
            Panel(tiles = true) {
                RowItem("Reduced motion", "Disable optional animation", NiteIcons.MotionPhotosOff,
                    trailing = { Switch(s.preferences.reducedMotion, { value -> vm.preferences { it.copy(reducedMotion = value) } }) })
            }
        }
        Destination.Companion -> CompanionSettings(s, vm)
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
        Destination.About->{Heading("NiteLM","by AllNite Co.");Mark(92.dp);Text("Version " + com.allniteco.nitelm.BuildConfig.VERSION_NAME,style=MaterialTheme.typography.titleLarge);Note("Local CPU inference with llama.cpp and independently published model weights. No bundled models, analytics or advertisements.");Section("Dependencies");listOf("AndroidX / Jetpack Compose","Kotlin and Kotlin coroutines","Material 3").forEach{RowItem(it,icon=NiteIcons.Description)};}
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

/** Settings → Voice Companion: the chosen one large and moving, then every companion by group, chosen with one tap. */
@Composable
private fun ColumnScope.CompanionSettings(s: UiState, vm: NiteViewModel) {
    val selected = VoiceCompanion.named(s.companion)
    val reduced = LocalReducedMotion.current
    val motion = remember { LiveMotion() }
    LaunchedEffect(reduced) {
        if (reduced) { motion.still(LiveMood.Listening); return@LaunchedEffect }
        var last = 0L
        while (true) withFrameNanos { now ->
            motion.step(if (last == 0L) 0f else (now - last) / 1e9f, 0f, LiveMood.Listening); last = now
        }
    }
    Note("Your companion in NiteLM Live. It changes only the look, never the answers or the voice.")
    // The hero sits in a soft pool of the companion's own colour, which glides to the next colour on selection.
    val wash by androidx.compose.animation.animateColorAsState(selected.tint,
        if (reduced) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(420), label = "wash")
    val dark = LocalDarkAppearance.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(chromeSurface()).drawBehind {
        drawRect(Brush.radialGradient(listOf(wash.copy(alpha = if (dark) .42f else .32f), wash.copy(alpha = 0f)),
            androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * .42f), size.maxDimension * .62f))
    }.padding(vertical = 24.dp)) {
        // Choosing another companion swaps the hero: the old one sinks away and the new one springs up in its place.
        androidx.compose.animation.AnimatedContent(selected, Modifier.fillMaxWidth(), transitionSpec = {
            if (reduced) androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150)) togetherWith
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150))
            else (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(.62f, androidx.compose.animation.core.Spring.StiffnessMediumLow), .6f)) togetherWith
                (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)) +
                    androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(160), .85f))
        }, label = "hero") { shown ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                LiveCompanion(Modifier.size(140.dp).clearAndSetSemantics { }, shown, motion)
                Text(shown.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)
                Text(shown.role, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompanionGroup.entries.forEach { group ->
            Section(group.title)
            Note(group.blurb)
            VoiceCompanion.entries.filter { it.group == group }.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { companion -> CompanionTile(companion, companion == selected) { vm.setCompanion(companion.name) } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RowScope.CompanionTile(companion: VoiceCompanion, on: Boolean, onSelect: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) .93f else 1f,
        androidx.compose.animation.core.spring(.55f, androidx.compose.animation.core.Spring.StiffnessMedium), label = "tile press")
    Box(Modifier.weight(1f).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(20.dp))
        .background(if (on) selectedChrome() else chromeSurface())
        .then(if (on) Modifier.border(2.dp, if (LocalDarkAppearance.current) companion.tint.copy(alpha = .9f)
            else androidx.compose.ui.graphics.lerp(companion.tint, Color.Black, .15f), RoundedCornerShape(20.dp)) else Modifier)
        .selectable(on, interactionSource = press, indication = null, role = Role.RadioButton, onClick = onSelect)
        .semantics(mergeDescendants = true) { contentDescription = "${companion.name}, ${companion.role}" }) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Still tiles are cached layers; the hero above is the one that moves.
            CompanionView(companion, Modifier.size(68.dp))
            Text(companion.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, color = ink)
        }
        androidx.compose.animation.AnimatedVisibility(on, Modifier.align(Alignment.TopEnd),
            enter = androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(.5f, androidx.compose.animation.core.Spring.StiffnessMedium)) +
                androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut()) {
            Icon(NiteIcons.CheckCircle, null, Modifier.padding(8.dp).size(18.dp), tint = ink)
        }
    }
}
