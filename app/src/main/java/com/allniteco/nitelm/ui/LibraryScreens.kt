package com.allniteco.nitelm.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.Library
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.SavedPrompt
import com.allniteco.nitelm.core.UiState
import com.allniteco.nitelm.core.builtInPrompts
import com.allniteco.nitelm.core.webAddress
import com.allniteco.nitelm.core.webLink
import java.io.File

/** Android's file picker, for the kinds of file NiteLM can read. */
@Composable
internal fun rememberFilePicker(onFile: (Uri) -> Unit): () -> Unit {
    // Any type: phones label Word and Markdown files in many ways, and an unreadable file is refused with a reason.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onFile) }
    return { picker.launch(arrayOf("*/*")) }
}

/** Android's photo picker: NiteLM is given only the pictures chosen, and needs no permission. */
@Composable
internal fun rememberPicturePicker(onPicture: (Uri) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(onPicture) }
    return { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** The phone's own camera app takes the picture, so NiteLM needs no camera permission. Null when the phone has none. */
@Composable
internal fun rememberCamera(onPicture: (Uri) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    if (!remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }) return null
    val shot = remember(context) { File(context.cacheDir, "camera/picture.jpg") }
    val place = remember(shot) { shot.parentFile!!.mkdirs(); FileProvider.getUriForFile(context, "${context.packageName}.camera", shot) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) onPicture(place) else shot.delete() }
    return { try { camera.launch(place) } catch (_: ActivityNotFoundException) { } }
}

/** Asks for the one page or topic to read. */
@Composable
internal fun WebDialog(onClose: () -> Unit, onRead: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val address = webAddress(text)
    AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest = onClose, title = { Text("Add from the web") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(text, { text = it.take(2000) }, singleLine = true, placeholder = { Text("Link or topic") }, shape = NiteChrome.fieldShape, colors = niteFieldColors())
            Text(when {
                address != null -> "Reads this one page from ${java.net.URI(address).host} and keeps its text on this phone."
                else -> "Paste a link to read that page, or type a topic to read its Wikipedia article. Only that is sent. Your chats stay on this phone."
            }, style = MaterialTheme.typography.bodyMedium)
        }
    }, confirmButton = { TextButton({ onRead(text) }, enabled = text.isNotBlank()) { Text("Read") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } })
}

/** Shown once, before web search is first turned on. */
@Composable
internal fun WebSearchDialog(onClose: () -> Unit, onAllow: () -> Unit) {
    AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest = onClose,
        icon = { Icon(NiteIcons.Language, null) }, title = { Text("Turn on web search?") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("NiteLM looks your question up first, answers from what it finds, and links the pages. The answer is still written on this phone.")
            Text("What is sent: your question, and the earlier question it continues if there is one. It goes to Keenable, a search company, which " +
                "keeps it with your IP address and may use it to improve and train its products. If Keenable is busy, Wikipedia is asked instead. A link in your message is opened directly.")
            Text("What is never sent: answers, files and memories. Email addresses and long numbers are taken out. You can turn this off at any time.")
        }
    }, confirmButton = { TextButton(onAllow) { Text("Turn on") } }, dismissButton = { TextButton(onClose) { Text("Not now") } })
}

/** Shown once, before the first deep search. */
@Composable
internal fun DeepSearchDialog(onClose: () -> Unit, onAllow: () -> Unit) {
    AlertDialog(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest = onClose,
        icon = { Icon(NiteIcons.Search, null) }, title = { Text("Use deep search?") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("For your next question, NiteLM makes up to three searches, opens the best pages in full and writes a longer answer from them. It can take a minute or more.")
            Text("What is sent: your question, the earlier question it continues if there is one, and searches worded from it. They go to Keenable, a search company, which " +
                "keeps them with your IP address and may use them to improve and train its products. If it is busy, Wikipedia is asked instead. NiteLM also opens up to five of the pages found, so those websites see your IP address too.")
            Text("What is never sent: answers, files and memories. Email addresses and long numbers are taken out.")
        }
    }, confirmButton = { TextButton(onAllow) { Text("Use it") } }, dismissButton = { TextButton(onClose) { Text("Not now") } })
}

/** What an answer drew on: web pages to open, and the names of files. */
@Composable
internal fun Sources(sources: List<String>, notice: (String) -> Unit) {
    val browser = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val pages = sources.mapNotNull(::webLink)
    val files = sources.filter { webLink(it) == null }
    if (pages.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pages.forEach { (title, url) ->
            Column(Modifier.widthIn(max = 200.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainer)
                .clickable(onClickLabel = "Open page") {
                    try { browser.openUri(url) } catch (_: IllegalArgumentException) { notice("No browser is available on this device.") }
                }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(java.net.URI(url).host.removePrefix("www."), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (files.isNotEmpty()) Text("From " + files.joinToString(", "), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
}

/** Moves chats, memories and files to a new phone, or keeps them safe: one file the person looks after. */
@Composable
internal fun BackupRows(state: UiState, vm: NiteViewModel) {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::backup) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::restore) }
    fun pick(launch: () -> Unit) = try { launch() } catch (_: ActivityNotFoundException) { vm.notice("No file picker is available on this device.") }
    val ready = state.ready && !state.storageError && !state.generating
    RowItem("Back up", "Chats, memories and added files in one file you choose a place for. Not encrypted; models are not included.", NiteIcons.Download,
        onClick = if (ready) ({ pick { save.launch("NiteLM backup ${java.time.LocalDate.now()}.zip") } }) else null)
    RowItem("Restore a backup", "Adds what is missing here. Nothing on this phone is replaced.", NiteIcons.FileOpen,
        onClick = if (ready) ({ pick { open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) } }) else null)
}

/** Speech to text through the phone's own voice typing; what was said goes to [onText]. */
@Composable
internal fun rememberDictation(notice: (String) -> Unit, onText: (String) -> Unit): () -> Unit {
    val result = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        answer.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
    }
    return {
        try {
            result.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true).putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message"))
        } catch (_: ActivityNotFoundException) { notice("This phone has no voice typing. The microphone on your keyboard may work instead.") }
    }
}

/** Typing "/" offers the saved prompts whose name starts the same way. */
@Composable
internal fun SlashPrompts(library: Library, draft: TextFieldState) {
    val typed by remember(draft) { derivedStateOf { draft.text.takeIf { it.startsWith("/") && it.length < 30 && it.none(Char::isWhitespace) }?.drop(1)?.toString() } }
    val prefix = typed ?: return
    val data by library.state.collectAsStateWithLifecycle()
    val matches = (data.prompts + builtInPrompts).distinctBy { it.name }.filter { it.name.startsWith(prefix, ignoreCase = true) }
    if (matches.isEmpty()) return
    Panel(Modifier.padding(bottom = 8.dp).heightIn(max = 232.dp).verticalScroll(rememberScrollState()), tiles = true) {
        matches.forEachIndexed { index, prompt ->
            if (index != 0) HorizontalDivider()
            Column(Modifier.fillMaxWidth().clickable { draft.setTextAndPlaceCursorAtEnd(prompt.text) }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text("/${prompt.name}", style = MaterialTheme.typography.bodyLarge)
                Text(prompt.text.trim(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** What NiteLM keeps in mind: everywhere, or only in [project]. */
@Composable
internal fun MemorySection(library: Library, project: String? = null) {
    val data by library.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    val memories = data.memories.filter { it.project == project }
    Section("Memory")
    Panel(tiles = true) {
        memories.forEach { memory ->
            RowItem(memory.text, icon = NiteIcons.Lightbulb, trailing = {
                ActionIcon(NiteIcons.DeleteOutline, "Forget ${memory.text}", { library.change { d -> d.copy(memories = d.memories - memory) } })
            })
            HorizontalDivider()
        }
        RowItem("Add a memory", if (project == null) "Or say “remember that…” in any chat" else "Used only in this project",
            NiteIcons.Add, onClick = { adding = true })
    }
    if (adding) TextDialog("Add a memory", "What should NiteLM remember?", 300, { adding = false }) { library.remember(it, project) }
}

/** The person's own "/" prompts. */
@Composable
internal fun PromptSection(library: Library) {
    val data by library.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    Section("Saved prompts")
    Panel(tiles = true) {
        data.prompts.forEach { prompt ->
            RowItem("/${prompt.name}", prompt.text.trim().take(80), NiteIcons.Bolt, trailing = {
                ActionIcon(NiteIcons.DeleteOutline, "Delete /${prompt.name}", { library.change { d -> d.copy(prompts = d.prompts - prompt) } })
            })
            HorizontalDivider()
        }
        RowItem("Add a prompt", "Type / in the message field to use one", NiteIcons.Add, onClick = { adding = true })
    }
    if (adding) TextDialog("Add a prompt", "Prompt text", 2000, { adding = false }, name = "Name, for example: translate") { text, name ->
        val prompt = SavedPrompt(name.lowercase().filter { it.isLetterOrDigit() || it == '-' }.take(24), text)
        if (prompt.name.isNotEmpty()) library.change { d -> d.copy(prompts = d.prompts.filter { it.name != prompt.name } + prompt) }
    }
}

/** A project's own instructions, files and memories. */
@Composable
internal fun ProjectPanel(library: Library, project: String) {
    val data by library.state.collectAsStateWithLifecycle()
    val pick = rememberFilePicker { library.add(it, null, project) }
    var editing by rememberSaveable(project) { mutableStateOf(false) }
    val instructions = data.instructions[project].orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Section("Instructions and files")
        Panel(tiles = true) {
            RowItem("Instructions", instructions.ifEmpty { "Tell NiteLM how to help in $project" }.take(120), NiteIcons.Tune, onClick = { editing = true })
            data.documents.filter { it.project == project }.forEach { file ->
                HorizontalDivider()
                RowItem(file.name, "Every chat in $project can use it", NiteIcons.Description, trailing = {
                    ActionIcon(NiteIcons.DeleteOutline, "Remove ${file.name}", { library.remove(file.id) })
                })
            }
            HorizontalDivider()
            RowItem(data.reading?.let { "Reading $it…" } ?: "Add a file", "PDF, Word, Excel, PowerPoint or text", NiteIcons.AttachFile,
                onClick = if (data.reading == null) pick else null)
        }
        MemorySection(library, project)
    }
    if (editing) TextDialog("Instructions for $project", "Instructions", 1000, { editing = false }, initial = instructions, allowEmpty = true) { text ->
        library.change { it.copy(instructions = if (text.isBlank()) it.instructions - project else it.instructions + (project to text.trim())) }
    }
}

@Composable
private fun TextDialog(title: String, label: String, limit: Int, onDismiss: () -> Unit, initial: String = "", allowEmpty: Boolean = false, onSave: (String) -> Unit) =
    TextDialog(title, label, limit, onDismiss, null, initial, allowEmpty) { text, _ -> onSave(text) }

@Composable
private fun TextDialog(title: String, label: String, limit: Int, onDismiss: () -> Unit, name: String?, initial: String = "", allowEmpty: Boolean = false,
    onSave: (String, String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var named by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (name != null) OutlinedTextField(named, { named = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(name) }, singleLine = true,
                    shape = NiteChrome.fieldShape, colors = niteFieldColors())
                OutlinedTextField(text, { text = it.take(limit) }, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = 2, maxLines = 6,
                    shape = NiteChrome.fieldShape, colors = niteFieldColors())
            }
        },
        confirmButton = {
            TextButton({ onSave(text, named); onDismiss() }, enabled = (allowEmpty || text.isNotBlank()) && (name == null || named.any(Char::isLetterOrDigit))) { Text("Save") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
