package com.allniteco.nitelm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allniteco.nitelm.core.LibraryData
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.Skill
import com.allniteco.nitelm.core.Tool
import com.allniteco.nitelm.core.UiState
import com.allniteco.nitelm.core.builtInSkills
import java.util.UUID

private fun Skill.line() = about.ifEmpty { instructions.take(80) }

/** Skills to start a chat with, and which tools NiteLM may use. */
@Composable
internal fun PluginsScreen(s: UiState, vm: NiteViewModel, explainWeb: () -> Unit, start: (String) -> Unit) = Page {
    val data by vm.library.state.collectAsStateWithLifecycle()
    // The id of the skill being written; a new one has its id from the start, for its files.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    Section("Skills")
    Panel(tiles = true) {
        (builtInSkills + data.skills).forEach { skill ->
            RowItem(skill.name, skill.line(), NiteIcons.Lightbulb,
                trailing = if (skill.builtIn) null else ({ ActionIcon(NiteIcons.Edit, "Edit ${skill.name}", { editing = skill.id }) }),
                onClick = if (s.generating) null else ({ start(skill.id) }))
            HorizontalDivider()
        }
        RowItem("Add a skill", "Your own instructions, questions and files", NiteIcons.Add, onClick = { editing = UUID.randomUUID().toString() })
    }
    Note("Tap a skill to start a chat with it. In a chat, choose one under + and Skills.")
    Section("Tools")
    Panel(tiles = true) {
        RowItem("Web search", "Sends your question to a search company first. Off until you turn it on.", NiteIcons.Language,
            trailing = { Switch(s.web, { if (!vm.toggleWeb()) explainWeb() }) })
        Tool.entries.forEach { tool ->
            HorizontalDivider()
            RowItem(tool.label, tool.about, when (tool) {
                Tool.Calculator -> NiteIcons.Tune
                Tool.Clock, Tool.Alarms -> NiteIcons.History
                Tool.Calendar -> NiteIcons.Checklist
                Tool.Drafts -> NiteIcons.Send
            }, trailing = { Switch(tool !in s.toolsOff, { vm.setTool(tool, it) }) })
        }
    }
    editing?.let { id -> SkillEditor(id, data, vm) { editing = null } }
}

/** Chooses the skill of the chat on screen. */
@Composable
internal fun SkillSheet(data: LibraryData, current: String?, onClose: () -> Unit, manage: () -> Unit, pick: (String?) -> Unit) = NiteSheet(onClose) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Skills")
        Panel(tiles = true) {
            val chosen = data.skill(current)?.id
            RowItem("None", "NiteLM as usual", trailing = { RadioButton(chosen == null, null) }, onClick = { pick(null) })
            (builtInSkills + data.skills).forEach { skill ->
                HorizontalDivider()
                RowItem(skill.name, skill.line(), trailing = { RadioButton(chosen == skill.id, null) }, onClick = { pick(skill.id) })
            }
        }
        RowItem("Add or change skills", icon = NiteIcons.Tune, onClick = manage)
    }
}

/** Writes the person's own skill [id], new or saved before. */
@Composable
private fun SkillEditor(id: String, data: LibraryData, vm: NiteViewModel, onClose: () -> Unit) = NiteSheet(onClose) {
    val saved = data.skills.firstOrNull { it.id == id }
    var name by rememberSaveable { mutableStateOf(saved?.name.orEmpty()) }
    var instructions by rememberSaveable { mutableStateOf(saved?.instructions.orEmpty()) }
    var starters by rememberSaveable { mutableStateOf(saved?.starters.orEmpty().joinToString("\n")) }
    val skill = Skill(id, name.trim(), instructions.trim(), starters.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(3))
    val complete = skill.name.isNotEmpty() && skill.instructions.isNotEmpty()
    fun save() = vm.library.change { d -> d.copy(skills = if (d.skills.any { it.id == id }) d.skills.map { if (it.id == id) skill else it } else d.skills + skill) }
    val pick = rememberFilePicker { vm.library.add(it, null, skill.files) }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading(if (saved == null) "Add a skill" else "Edit skill")
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
            shape = NiteChrome.fieldShape, colors = niteFieldColors())
        // shortcut: 1000 characters, about a seventh of the smallest model memory; raise it once chats run with more than 2,048 tokens.
        OutlinedTextField(instructions, { instructions = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text("Instructions") }, minLines = 3, maxLines = 8,
            supportingText = { Text("What NiteLM should do in these chats. Short and plain works best. ${instructions.length}/1000") },
            shape = NiteChrome.fieldShape, colors = niteFieldColors())
        OutlinedTextField(starters, { starters = it.take(400) }, Modifier.fillMaxWidth(), label = { Text("Questions to start with (optional)") }, minLines = 2, maxLines = 4,
            supportingText = { Text("One on each line, up to three") }, shape = NiteChrome.fieldShape, colors = niteFieldColors())
        Panel(tiles = true) {
            data.documents.filter { it.project == skill.files }.forEach { file ->
                RowItem(file.name, "Every chat with this skill can use it", NiteIcons.Description, trailing = {
                    ActionIcon(NiteIcons.DeleteOutline, "Remove ${file.name}", { vm.library.remove(file.id) })
                })
                HorizontalDivider()
            }
            RowItem(data.reading?.let { "Reading $it…" } ?: "Add a file", if (complete) "PDF, Word, Excel, PowerPoint or text" else "Name the skill and write its instructions first",
                NiteIcons.AttachFile, onClick = if (complete && data.reading == null) ({ save(); pick() }) else null)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
            if (saved != null) TextButton({ vm.deleteSkill(saved); onClose() }) { Text("Delete skill") }
            Button({ save(); onClose() }, enabled = complete) { Text("Save") }
        }
    }
}
