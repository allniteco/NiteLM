package com.allniteco.nitelm.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.Library
import com.allniteco.nitelm.core.SavedPrompt
import com.allniteco.nitelm.core.builtInPrompts
import com.allniteco.nitelm.core.webAddress

/** Android's file picker, for the kinds of file NiteLM can read. */
@Composable
internal fun rememberFilePicker(onFile: (Uri) -> Unit): () -> Unit {
    // Any type: phones label Word and Markdown files in many ways, and an unreadable file is refused with a reason.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onFile) }
    return { picker.launch(arrayOf("*/*")) }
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

/** The files added to [chat], above the message field, each removable. */
@Composable
internal fun ChatFiles(library: Library, chat: Conversation?) {
    val data by library.state.collectAsStateWithLifecycle()
    val files = data.documents.filter { chat != null && chat.id in it.chats }
    if (files.isEmpty() && data.reading == null) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        files.forEach { file ->
            Row(Modifier.clip(NiteChrome.capsule).background(selectedChrome()).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(NiteIcons.Description, null, Modifier.size(18.dp))
                Text(file.name, Modifier.widthIn(max = 180.dp).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge)
                ActionIcon(NiteIcons.Close, "Remove ${file.name}", {
                    library.change { d -> d.copy(documents = d.documents.filter { it.id != file.id }) }
                })
            }
        }
        data.reading?.let {
            Text("Reading $it…", Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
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
                    ActionIcon(NiteIcons.DeleteOutline, "Remove ${file.name}", { library.change { d -> d.copy(documents = d.documents.filter { it.id != file.id }) } })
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
