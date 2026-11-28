@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.allniteco.nitelm.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import android.os.BatteryManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.allniteco.nitelm.core.*
import java.text.DateFormat
import java.util.Date

@Composable private fun Page(content:@Composable ColumnScope.()->Unit) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) { content() } }
@Composable private fun LinkRow(title:String,desc:String,icon:ImageVector,onClick:()->Unit) { RowItem(title,desc,icon,trailing={Icon(Icons.Outlined.ChevronRight,null)},onClick=onClick) }
@Composable private fun Empty(title:String,desc:String,icon:ImageVector,action:String?=null,onAction:()->Unit={}) { Panel { Icon(icon,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(32.dp));Text(title,style=MaterialTheme.typography.titleLarge);Text(desc,style=MaterialTheme.typography.bodyMedium);if(action!=null)TextButton(onClick=onAction){Text(action)} } }
@Composable fun HistoryScreen(s:UiState,open:(String)->Unit,projects:()->Unit,projectOnly:Boolean,manage:(String)->Unit) {
    var query by rememberSaveable { mutableStateOf("") };var filter by rememberSaveable { mutableStateOf("All") }
    val items=s.conversations.filter{c->(filter=="All" || c.project==filter) && (c.title.contains(query,true)||c.messages.any{it.text.contains(query,true)})}.sortedWith(compareByDescending<Conversation>{it.pinned}.thenByDescending{it.updatedAt})
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=12.dp)) {
        item { Heading(if(projectOnly)"Projects" else "Conversations","Your conversations, organized and easy to find.") }
        item { OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,leadingIcon={Icon(Icons.Outlined.Search,null)},placeholder={Text("Search conversations")}) }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){(listOf("All","Personal","Research","Work")+s.conversations.map{it.project}).distinct().forEach { f->FilterChip(filter==f,{filter=f},{Text(f)}) }} }
        if(!projectOnly)item{LinkRow("Projects","Organize your conversations",Icons.Outlined.Folder,projects)}
        if(items.isEmpty())item { Empty("No conversations found","Start a new conversation or change the search filter.",Icons.Outlined.ChatBubbleOutline) }
        items(items,key={it.id}) { c->Panel(tiles = true) { RowItem(c.title,"${c.project} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(c.updatedAt))}",if(c.pinned) Icons.Outlined.PushPin else Icons.Outlined.ChatBubbleOutline,trailing={ActionIcon(Icons.Outlined.MoreVert,"Manage ${c.title}",{manage(c.id)})},onClick={open(c.id)}) } }
    }
}
@Composable fun ManageScreen(s:UiState,vm:NiteViewModel,open:(String?)->Unit) {
    val c=s.active;val ctx=LocalContext.current;var rename by remember {mutableStateOf(false)};var project by remember{mutableStateOf(false)};var deletion by remember{mutableStateOf(false)};var text by remember{mutableStateOf("")}
    Page { if(c==null){Empty("No conversation selected","Open a conversation from history.",Icons.Outlined.ChatBubbleOutline);return@Page}
        Heading(c.title,"${c.messages.size} messages · ${c.project}")
        val related=s.conversations.filter{it.parentId==c.id||it.id==c.parentId|| (c.parentId!=null && it.parentId==c.parentId && it.id!=c.id)}
        Panel { Section("Conversation branches");Note("Original conversation and alternative versions");RowItem(c.title,"Current branch",Icons.Outlined.AccountTree);related.forEach{r->LinkRow(r.title,"Related branch",Icons.Outlined.SubdirectoryArrowRight){open(r.id)}};OutlinedButton(onClick={vm.branch(c.id)},enabled=!s.generating){Text("Create branch")} }
        LinkRow("Rename","Change the conversation title",Icons.Outlined.Edit){text=c.title;rename=true}
        LinkRow("Move to project",c.project,Icons.Outlined.Folder){text=c.project;project=true}
        LinkRow(if(c.pinned)"Unpin" else "Pin","Keep important conversations accessible",Icons.Outlined.PushPin){vm.modify(c.id){it.copy(pinned=!it.pinned)}}
        LinkRow(if(c.bookmarked)"Remove bookmark" else "Bookmark","Save for quick access",Icons.Outlined.BookmarkBorder){vm.modify(c.id){it.copy(bookmarked=!it.bookmarked)}}
        LinkRow("Export / share","Share Markdown-formatted text",Icons.Outlined.Share){val data=c.messages.joinToString("\n\n"){"## ${if(it.user)"You" else if(it.demo)"NiteLM (scripted preview)" else "NiteLM"}\n${it.text}"};ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,data)},"Export conversation"))}
        LinkRow("Duplicate","Create an independent copy",Icons.Outlined.ContentCopy){vm.duplicate(c.id)}
        LinkRow("Delete","Remove this conversation from local history",Icons.Outlined.DeleteOutline){if(!s.generating)deletion=true else vm.notice("Stop generation first.")}
    }
    if((rename||project)&&c!=null) AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest={rename=false;project=false},title={Text(if(rename)"Rename conversation" else "Move to project")},text={OutlinedTextField(text,{text=it},singleLine=true)},confirmButton={TextButton(onClick={vm.modify(c.id){if(rename)it.copy(title=text.trim().take(100))else it.copy(project=text.trim().take(50))};rename=false;project=false},enabled=text.isNotBlank()){Text("Save")}},dismissButton={TextButton(onClick={rename=false;project=false}){Text("Cancel")}})
    if(deletion&&c!=null)AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest={deletion=false},title={Text("Delete conversation?")},text={Text("This removes the saved conversation from NiteLM.")},confirmButton={TextButton(onClick={vm.delete(c.id);deletion=false;open(null)}){Text("Delete")}},dismissButton={TextButton(onClick={deletion=false}){Text("Cancel")}})
}
@Composable fun ModelsScreen(details:(String)->Unit,go:(Destination)->Unit) {
    var query by rememberSaveable{mutableStateOf("")};var filter by rememberSaveable{mutableStateOf("All")}
    val models=CandidateCatalog.filter(query,filter)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),contentPadding=PaddingValues(bottom=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item{Heading("AI Model Store","Browse models and import the local Qwen artifact")}
        item{OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),leadingIcon={Icon(Icons.Outlined.Search,null)},singleLine=true,placeholder={Text("Search models")})}
        item{Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("All","Chat","Reasoning","Vision","Audio","Embeddings").forEach{f->FilterChip(filter==f,{filter=f},{Text(f)})}}}
        item{Panel(selected=true){Text("Your hardware. Your intelligence.",style=MaterialTheme.typography.titleMedium);Note("Qwen3.5-0.8B Q4_K_M is the reference artifact for local CPU inference. Other candidates are listed for future evaluation.");TextButton(onClick={go(Destination.Recommend)}){Text("Model recommendations")}}}
        item{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton({go(Destination.Installed)},Modifier.weight(1f)){Text("Installed")};OutlinedButton({go(Destination.Downloads)},Modifier.weight(1f)){Text("Downloads")}}}
        item{Section("Models (${models.size})")}
        if(models.isEmpty())item{Empty("No matching models","Try a different search.",Icons.Outlined.Search)}
        items(models, key = { it.id }) { model ->
            Panel(tiles = true) {
                RowItem(model.name, "${model.publisher} · ${model.parameters} parameters",
                    Icons.Outlined.Memory, trailing = { Icon(Icons.Outlined.ChevronRight, null) },
                    onClick = { details(model.id) })
            }
        }
        item{LinkRow("Import model","Select a local GGUF file",Icons.Outlined.FileOpen){go(Destination.Import)}}
    }
}
@Composable fun ModelDetails(m:ModelCandidate,go:(Destination)->Unit) {
    if (m.id == "qwen-lite") {
        Page {
            Heading("Qwen3.5-0.8B", "Qwen · quantized by Unsloth")
            RowItem("Reference artifact", "Q4_K_M GGUF · 532,517,120 bytes")
            RowItem("License", "Apache 2.0")
            RowItem("Execution location", "This device · ARM64 CPU")
            RowItem("Capabilities", "Text chat · offline after import")
            Button({go(Destination.Import)}) { Text("Import local file") }
            TextButton({go(Destination.Installed)}) { Text("Installed models") }
        }
        return
    }
    var variant by rememberSaveable(m.id){mutableStateOf("Q4")}
    Page { Heading(m.name,"${m.publisher} · ${m.capability}");Panel(selected=true){RowItem("${m.parameters} parameters",m.tier,Icons.Outlined.Memory);Text(m.description);Note("Candidate metadata · no installed model")};Section("Model information");listOf("Publisher" to m.publisher,"Parameters" to m.parameters,"Runtime" to "Pending validation","Context length" to "Not verified","License" to "Review required","File size" to "Unknown","Required RAM" to "Not measured").forEach{(a,b)->RowItem(a,b)};Section("Quantization preference");Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("Q2","Q3","Q4","Q5","Q6","Q8").forEach{q->FilterChip(variant==q,{variant=q},{Text(q)})}};Note("Selection is illustrative. Actual variants depend on the chosen artifact.");Section("Execution location");RowItem("This device","Local execution planned",Icons.Outlined.PhoneAndroid);RowItem("Personal computer","Not connected · future capability",Icons.Outlined.Computer);RowItem("Authorized cloud","Disabled · future capability",Icons.Outlined.CloudOff);Button(onClick={},enabled=false,modifier=Modifier.fillMaxWidth()){Text("Download unavailable")};TextButton({go(Destination.Models)}){Text("Back to Model Store")}}
}
@Composable fun IntelligenceScreen(s:UiState,vm:NiteViewModel,go:(Destination)->Unit) {
    Page { Heading("Intelligence Control Center","Choose how NiteLM thinks, runs and uses your device.");Mode.entries.forEach { mode ->
        Panel(selected = s.preferences.mode == mode, tiles = true) {
            RowItem(mode.name, mode.description, modeIcon(mode),
                trailing = { RadioButton(s.preferences.mode == mode, onClick = null) },
                onClick = { vm.preferences { it.copy(mode = mode) } })
        }
    };Panel(selected=true){Text(s.preferences.mode.name,style=MaterialTheme.typography.titleLarge);Text(s.preferences.mode.description);Note("Mode preference saved · CPU execution uses Inference Configuration")};Section("Execution location");RowItem("This device","Local CPU inference",Icons.Outlined.PhoneAndroid,trailing={Icon(Icons.Outlined.CheckCircle,null,tint=MaterialTheme.colorScheme.primary)});RowItem("My computer","Unavailable",Icons.Outlined.Computer);RowItem("Authorized cloud","Unavailable · no network permission",Icons.Outlined.CloudOff);Section("Configuration");LinkRow("Model Store","Browse model candidates",Icons.Outlined.Storefront){go(Destination.Models)};LinkRow("Hardware capability","View actual available device resources",Icons.Outlined.DeveloperBoard){go(Destination.Hardware)};LinkRow("Model recommendations","Device information and candidate models",Icons.Outlined.AutoAwesome){go(Destination.Recommend)};LinkRow("Inference configuration","Saved settings for a future runtime",Icons.Outlined.Tune){go(Destination.Configuration)};LinkRow("Model benchmarks","Latest local inference timings",Icons.Outlined.Speed){go(Destination.Benchmarks)};LinkRow("Privacy","Local data controls",Icons.Outlined.Shield){go(Destination.Privacy)}}
}
private data class DeviceInfo(val ram:Long,val freeRam:Long,val totalDisk:Long,val freeDisk:Long,val battery:Int,val cpu:Int,val lowMemory:Boolean,val charging:Boolean)
private fun device(context:Context):DeviceInfo {val am=context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager;val mem=ActivityManager.MemoryInfo().also{am.getMemoryInfo(it)};val stat=StatFs(context.filesDir.path);val bm=context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager;return DeviceInfo(mem.totalMem,mem.availMem,stat.totalBytes,stat.availableBytes,bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),Runtime.getRuntime().availableProcessors(),mem.lowMemory,bm.isCharging)}
private fun gb(v:Long)=String.format(java.util.Locale.ROOT,"%.2f GB",v/1e9)
@Composable fun ModelUtility(route:Destination,s:UiState,vm:NiteViewModel,go:(Destination)->Unit) {
    val ctx=LocalContext.current;var d by remember{mutableStateOf(device(ctx))};val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->uri?.let(vm::select)}
    Page { when(route){
        Destination.Installed -> {
            Heading("Installed Models", "Manage models in private storage.")
            Note(s.runtime.label)
            if (s.runtime == RuntimeState.Loading) TextButton(vm::cancelModelOperation) { Text("Cancel loading") }
            Panel {
                Text("${s.models.size} models · ${gb(s.models.sumOf { it.size })}")
                Note("${gb(d.freeDisk)} free on this device")
            }
            for (model in s.models) Panel(selected = s.model == model) {
                RowItem(model.name, "${model.label} · ${gb(model.size)}", Icons.Outlined.Memory)
                Note(if (model.referenceArtifact) "Reference checksum matched" else "User-imported · provenance unverified")
                Row {
                    if (s.model == model) TextButton(vm::unload, enabled = !s.modelBusy && !s.generating) { Text("Unload") }
                    else TextButton({vm.activate(model)}, enabled = !s.modelBusy && !s.generating) { Text("Activate") }
                    TextButton({vm.remove(model)}, enabled = !s.modelBusy && !s.generating) { Text("Remove") }
                }
            }
            LinkRow("Import model", "Choose a local GGUF file", Icons.Outlined.FileOpen) { go(Destination.Import) }
        }
        Destination.Downloads->{Heading("Model Downloads","Track model transfers and verification.");Panel{Text("Available device storage",style=MaterialTheme.typography.titleMedium);Text(gb(d.freeDisk),style=MaterialTheme.typography.headlineMedium);LinearProgressIndicator(progress={((d.totalDisk-d.freeDisk).toFloat()/d.totalDisk.coerceAtLeast(1)).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth());Note("${gb(d.totalDisk)} total filesystem capacity")};var tab by rememberSaveable{mutableStateOf("All")};Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("All","Active","Queued","Paused","Completed","Failed").forEach{f->FilterChip(tab==f,{tab=f},{Text(f)})}};Empty("No ${if(tab=="All")"downloads" else tab.lowercase()+" downloads"}","Transfer service is not connected yet. Use Import Model to install a GGUF file from this device.",Icons.Outlined.Download,"Browse models"){go(Destination.Models)}}
        Destination.Hardware,Destination.Recommend->{Heading(if(route==Destination.Hardware)"Your device" else "Model Recommendations","Live device information");Panel{RowItem(Build.MANUFACTURER+" "+Build.MODEL,"Android ${Build.VERSION.RELEASE} · ${Build.SUPPORTED_ABIS.joinToString()}",Icons.Outlined.PhoneAndroid);RowItem("RAM","${gb(d.freeRam)} available of ${gb(d.ram)}",Icons.Outlined.Memory);RowItem("CPU","${d.cpu} logical processors available to app",Icons.Outlined.DeveloperBoard);RowItem("Storage","${gb(d.freeDisk)} free",Icons.Outlined.Storage);RowItem("Battery",if(d.battery in 0..100)"${d.battery}% · ${if(d.charging) "Charging" else "On battery"}" else "Unavailable",Icons.Outlined.BatteryStd);RowItem("Memory pressure",if(d.lowMemory)"Low memory reported" else "No low-memory flag",Icons.Outlined.Info);OutlinedButton({d=device(ctx)}){Text("Refresh")}};if(route==Destination.Recommend){Section("Reference model");Panel(selected=true){Text("Qwen 3.5 · 0.8B",style=MaterialTheme.typography.titleLarge);Note("Q4_K_M reference model for local CPU inference.");TextButton({go(Destination.Models)}){Text("View candidates")}}}else{RowItem("GPU / NPU","Backend availability not tested",Icons.Outlined.Memory);RowItem("Thermal state","${thermalLabel(ctx)}",Icons.Outlined.Thermostat)}}
        Destination.Configuration->{Heading("Inference Configuration","Settings apply to the next local request");val p=s.preferences;SettingSlider("Context length",p.context.toFloat(),512f..8192f,15,"${p.context} tokens"){v->vm.preferences{it.copy(context=v.toInt(),outputTokens=minOf(it.outputTokens,v.toInt()-1))}};SettingSlider("Temperature",p.temperature,0f..2f,19,String.format(java.util.Locale.ROOT,"%.2f",p.temperature)){v->vm.preferences{it.copy(temperature=v)}};SettingSlider("Top-p",p.topP,0.1f..1f,17,String.format(java.util.Locale.ROOT,"%.2f",p.topP)){v->vm.preferences{it.copy(topP=v)}};SettingSlider("Presence penalty",p.presencePenalty,0f..2f,19,String.format(java.util.Locale.ROOT,"%.2f",p.presencePenalty)){v->vm.preferences{it.copy(presencePenalty=v)}};SettingSlider("Top-k",p.topK.toFloat(),1f..100f,98,"${p.topK}"){v->vm.preferences{it.copy(topK=v.toInt())}};OutlinedTextField(if(p.seed == -1) "" else p.seed.toString(),{v->if(v.isBlank() || v.toIntOrNull()!=null)vm.preferences{it.copy(seed=v.toIntOrNull()?:-1)}},label={Text("Seed (blank for random)")},singleLine=true);SettingSlider("CPU threads",p.threads.toFloat(),1f..8f,6,"${p.threads}"){v->vm.preferences{it.copy(threads=v.toInt())}};SettingSlider("Maximum output",p.outputTokens.toFloat(),32f..minOf(2048f,p.context-1f),0,"${p.outputTokens} tokens"){v->vm.preferences{it.copy(outputTokens=v.toInt())}};OutlinedButton({vm.preferences{it.copy(context=2048,temperature=1f,topP=1f,threads=defaultInferenceThreads(),outputTokens=512,topK=20,seed=-1,presencePenalty=2f)}}){Text("Restore defaults")}}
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
@Composable private fun SettingSlider(name:String,value:Float,range:ClosedFloatingPointRange<Float>,steps:Int,label:String,change:(Float)->Unit){Panel{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(name,style=MaterialTheme.typography.titleMedium);Text(label)};Slider(value=value,onValueChange=change,valueRange=range,steps=steps)}}
@Composable fun SettingsScreen(route:Destination,s:UiState,vm:NiteViewModel,go:(Destination)->Unit) {
    val ctx=LocalContext.current;var clear by remember{mutableStateOf(false)}
    Page { when(route){
        Destination.Settings -> {
            Section("Your NiteLM")
            Panel(tiles = true) {
                LinkRow("Personalization", "Local profile and response preferences", Icons.Outlined.PersonOutline) { go(Destination.Personalization) }
                HorizontalDivider()
                LinkRow("Appearance", s.preferences.theme.name, Icons.Outlined.Palette) { go(Destination.Appearance) }
                HorizontalDivider()
                LinkRow("Language & accessibility", "Display and text preferences", Icons.Outlined.Language) {
                    go(Destination.Accessibility)
                }
            }
            Section("On-device intelligence")
            Panel(tiles = true) {
                LinkRow("Intelligence", "Modes, hardware and inference settings", Icons.Outlined.AutoAwesome) {
                    go(Destination.Intelligence)
                }
                HorizontalDivider()
                LinkRow("Model Store", "Browse and import GGUF models", Icons.Outlined.Storefront) { go(Destination.Models) }
            }
            Section("Data & support")
            Panel(tiles = true) {
                LinkRow("Privacy Center", "Control your data", Icons.Outlined.Shield) { go(Destination.Privacy) }
                HorizontalDivider()
                LinkRow("Storage management", "Local data and capacity", Icons.Outlined.Storage) { go(Destination.Storage) }
                HorizontalDivider()
                LinkRow("About NiteLM", "Version and dependency notices", Icons.Outlined.Info) { go(Destination.About) }
            }
        }
        Destination.Personalization -> {
            var name by rememberSaveable { mutableStateOf(s.preferences.localName) }
            var instructions by rememberSaveable { mutableStateOf(s.preferences.customInstructions) }
            Section("Local profile")
            OutlinedTextField(name, { name = it.take(48) }, Modifier.fillMaxWidth(),
                label = { Text("Display name") }, singleLine = true)
            Section("Response preferences")
            OutlinedTextField(instructions, { instructions = it.take(600) }, Modifier.fillMaxWidth(),
                label = { Text("Custom instructions") }, minLines = 3, maxLines = 6,
                supportingText = { Text("Included in new local requests. ${instructions.length}/600") })
            Button(onClick = { vm.preferences { it.copy(localName = name.trim(), customInstructions = instructions.trim()) } },
                enabled = name.trim() != s.preferences.localName || instructions.trim() != s.preferences.customInstructions) {
                Text("Save personalization")
            }
            RowItem("Use earlier messages", "Include earlier turns from the current chat in local requests",
                Icons.Outlined.History, trailing = {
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
                            ThemeChoice.System -> "Follow device appearance"
                            ThemeChoice.Light -> "White background"
                            ThemeChoice.Dark -> "Charcoal surfaces"
                            ThemeChoice.Black -> "Pure black surfaces"
                        },
                        Icons.Outlined.Palette,
                        trailing = { RadioButton(s.preferences.theme == theme, onClick = null) },
                        onClick = select,
                    )
                }
            }
            Section("Motion")
            Panel(tiles = true) {
                RowItem("Reduced motion", "Disable optional animation", Icons.Outlined.MotionPhotosOff,
                    trailing = { Switch(s.preferences.reducedMotion, { value -> vm.preferences { it.copy(reducedMotion = value) } }) })
            }
        }
        Destination.Accessibility->{Heading("Language & Accessibility","Readable, comfortable interaction.");RowItem("Language","English · additional translations not yet implemented",Icons.Outlined.Language);SettingSlider("Text size",s.preferences.textScale,.85f..1.4f,10,"${(s.preferences.textScale*100).toInt()}%"){v->vm.preferences{it.copy(textScale=v)}};RowItem("Reduced motion","Saved accessibility preference",Icons.Outlined.MotionPhotosOff,trailing={Switch(s.preferences.reducedMotion,{v->vm.preferences{it.copy(reducedMotion=v)}})});Note("Android system font scaling is respected. TalkBack labels are supplied for icon actions; device accessibility testing remains pending.")}
        Destination.Privacy->{Heading("Privacy Center","Your intelligence. Your data. Your control.");Panel(selected=true){RowItem("On-device inference","This build has no Internet permission",Icons.Outlined.Shield);Note("Conversations are saved in app-private local storage. Additional application-level encryption is not implemented yet. Android backup is disabled.")};RowItem("Remote inference","Unavailable",Icons.Outlined.CloudOff);RowItem("Telemetry and advertising","Not included",Icons.Outlined.VisibilityOff);LinkRow("Manage local data","Review and delete saved conversations",Icons.Outlined.Storage){go(Destination.Storage)}}
        Destination.Storage->{val d=remember{device(ctx)};Heading("Storage Management","Manage local conversation data.");Panel{Text(gb(d.freeDisk),style=MaterialTheme.typography.headlineLarge);Note("Free of ${gb(d.totalDisk)} device filesystem capacity")};RowItem("Conversations","${s.conversations.size} saved conversations",Icons.Outlined.ChatBubbleOutline);RowItem("Installed models","${s.models.size} · ${gb(s.models.sumOf { it.size })}",Icons.Outlined.Layers);OutlinedButton(onClick={clear=true},enabled=!s.generating && s.conversations.isNotEmpty()){Text("Delete all conversations")};Note("Deletion removes local records; this is not secure physical erasure.")}
        Destination.About->{Heading("NiteLM","by AllNite Co.");Mark(92.dp);Text("Version 0.1.0 · Phase 2",style=MaterialTheme.typography.titleLarge);Text("Your intelligence. Your hardware. Your data. Your control.");Note("Local CPU inference with llama.cpp and independently published model weights. No bundled models, analytics or advertisements.");Section("Dependencies");listOf("AndroidX / Jetpack Compose","Kotlin and Kotlin coroutines","Material 3").forEach{RowItem(it,"License and dependency audit before distribution",Icons.Outlined.Description)};Note("See project documentation for development notes and verification status.")}
        else->Unit
    }}
    if(clear)AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest={clear=false},title={Text("Delete all conversations?")},text={Text("All saved conversation records will be removed from this application.")},confirmButton={TextButton({vm.clear();clear=false}){Text("Delete all")}},dismissButton={TextButton({clear=false}){Text("Cancel")}})
}
@Composable fun Workspace(route:Destination,go:(Destination)->Unit,pick:()->Unit){Page{Heading(route.label,"Future intelligence workspace");when(route){Destination.Knowledge->Empty("Document intelligence","Select a file for a preview. Document extraction, indexing and AI retrieval are not implemented.",Icons.Outlined.Description,"Choose file",pick);Destination.Voice->Empty("Voice intelligence","Speech recognition and synthesis require validated local models. Microphone access is not requested in Phase 1.",Icons.Outlined.Mic);Destination.Vision->Empty("Image intelligence","Choose an image file. Vision analysis is not available yet.",Icons.Outlined.CameraAlt,"Choose file",pick);Destination.Research->Empty("Research workspace","Web retrieval, citation verification and tool execution require future integrations.",Icons.Outlined.Science);else->Empty("Tools","Additional intelligence tools are planned.",Icons.Outlined.Build)};LinkRow("Model Store","Explore future model capabilities",Icons.Outlined.Storefront){go(Destination.Models)}}}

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
