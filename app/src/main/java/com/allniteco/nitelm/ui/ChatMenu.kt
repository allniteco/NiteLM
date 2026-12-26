package com.allniteco.nitelm.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.core.appendMarkdownTo

/** Sends the conversation as Markdown text, or asks for an export when it is too long for a share intent. */
internal fun shareConversation(context: Context, vm: NiteViewModel, chat: Conversation) {
    if (chat.messages.sumOf { it.text.length.toLong() + 60 } > 60_000) {
        vm.notice("Use Export Markdown for this long conversation.")
        return
    }
    val data = buildString { chat.appendMarkdownTo(this) }
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, data)
    }, "Share conversation"))
}

/**
 * Reference (ChatGPT's chat menus): a large rounded card next to what was pressed, icon rows, Delete in red last.
 * From the top bar it also leads with New chat and names the chat it acts on.
 */
@Composable
internal fun ChatMenu(
    chat: Conversation,
    expanded: Boolean,
    onDismiss: () -> Unit,
    vm: NiteViewModel,
    generating: Boolean,
    onNewChat: (() -> Unit)? = null,
    onBranches: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var editing by rememberSaveable(chat.id) { mutableStateOf<String?>(null) } // "rename" or "project"
    var text by rememberSaveable(chat.id) { mutableStateOf("") }
    var deleting by rememberSaveable(chat.id) { mutableStateOf(false) }

    @Composable
    fun Item(label: String, icon: ImageVector, color: Color = colors.onSurface, enabled: Boolean = true, action: () -> Unit) =
        DropdownMenuItem(
            text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
            leadingIcon = { Icon(icon, null) },
            onClick = { onDismiss(); action() },
            enabled = enabled,
            colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color),
            contentPadding = PaddingValues(horizontal = 20.dp),
        )

    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 232.dp),
        containerColor = colors.surfaceContainer, tonalElevation = 0.dp, shadowElevation = 8.dp,
        shape = RoundedCornerShape(28.dp),
        border = colors.chromeBorder(),
    ) {
        if (onNewChat != null) {
            Item("New chat", NiteIcons.Edit, enabled = !generating, action = onNewChat)
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant.copy(alpha = .5f))
            Text(
                chat.title,
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Item("Share", NiteIcons.Share) { shareConversation(context, vm, chat) }
        if (!chat.temporary) {
        Item(if (chat.pinned) "Unpin" else "Pin", NiteIcons.PushPin) { vm.modify(chat.id) { it.copy(pinned = !it.pinned) } }
        Item("Rename", NiteIcons.Edit) { text = chat.title; editing = "rename" }
        Item("Move to project", NiteIcons.Folder) { text = chat.project; editing = "project" }
        Item(if (chat.bookmarked) "Remove bookmark" else "Bookmark", NiteIcons.BookmarkBorder) {
            vm.modify(chat.id) { it.copy(bookmarked = !it.bookmarked) }
        }
        if (onBranches != null) Item("Branches and export", NiteIcons.AccountTree, action = onBranches)
        Item("Duplicate", NiteIcons.ContentCopy) { vm.duplicate(chat.id) }
        }
        Item("Delete", NiteIcons.DeleteOutline, color = colors.error, enabled = !generating) { deleting = true }
    }

    editing?.let { kind ->
        val rename = kind == "rename"
        AlertDialog(
            containerColor = colors.surface, tonalElevation = 0.dp, onDismissRequest = { editing = null },
            title = { Text(if (rename) "Rename conversation" else "Move to project") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, shape = NiteChrome.fieldShape, colors = niteFieldColors()) },
            confirmButton = {
                TextButton(onClick = {
                    vm.modify(chat.id) { if (rename) it.copy(title = text.trim().take(100)) else it.copy(project = text.trim().take(50)) }
                    editing = null
                }, enabled = text.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
    if (deleting) AlertDialog(
        containerColor = colors.surface, tonalElevation = 0.dp, onDismissRequest = { deleting = false },
        title = { Text("Delete chat?") },
        text = { Text("This removes “${chat.title}” from NiteLM.") },
        confirmButton = { TextButton(onClick = { vm.delete(chat.id); deleting = false }) { Text("Delete", color = colors.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}
