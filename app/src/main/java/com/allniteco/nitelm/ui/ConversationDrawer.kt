package com.allniteco.nitelm.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ConversationDrawer(
    state: UiState,
    drawer: DrawerState,
    openChat: (String?) -> Unit,
    go: (Destination) -> Unit,
    manage: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var bookmarkedOnly by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val matches = remember(state.conversations, query, bookmarkedOnly) {
        state.conversations.filter { item ->
            (!bookmarkedOnly || item.bookmarked) &&
                (item.title.contains(query, true) || item.messages.any { it.text.contains(query, true) })
        }.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAt })
    }
    val drawerColor = if (LocalDarkAppearance.current) Color(0xFF202124) else Color(0xFFF5F6FA)
    ModalDrawerSheet(
        drawerState = drawer,
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(.82f).semantics { if (drawer.isClosed) hideFromAccessibility() },
        drawerShape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp),
        drawerContainerColor = drawerColor,
        drawerTonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("NiteLM", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                ChromeAction(Icons.Outlined.Search, "Search drawer", { searching = !searching; query = "" })
            }
            if (searching) OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text("Find a conversation") }, singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                shape = RoundedCornerShape(24.dp),
            )
            Box(Modifier.weight(1f)) {
            FrostedViewport(Modifier.fillMaxSize(), drawerColor, enabled = drawer.isOpen) {
            LazyColumn(Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 82.dp)) {
                if (query.isBlank()) {
                    item("links") {
                        Panel(tiles = true) {
                        RowItem("All conversations", icon = Icons.Outlined.History, onClick = { go(Destination.History) })
                        RowItem("Projects", icon = Icons.Outlined.Folder, onClick = { go(Destination.Projects) })
                        RowItem("Model Store", icon = Icons.Outlined.Memory, onClick = { go(Destination.Models) })
                        RowItem("Intelligence", icon = Icons.Outlined.Tune, onClick = { go(Destination.Intelligence) })
                        RowItem("Customize appearance", icon = Icons.Outlined.Palette, onClick = { go(Destination.Appearance) })
                        }
                    }
                }
                item("filters") {
                    FilterChip(bookmarkedOnly, { bookmarkedOnly = !bookmarkedOnly }, { Text("Bookmarked") })
                }
                if (matches.isEmpty()) item("empty") {
                    Text("No conversations found", Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(matches, key = { _, chat -> chat.id }) { index, chat ->
                    if (index == 0 || (query.isBlank() && !chat.pinned && matches[index - 1].pinned)) {
                        Section(if (query.isNotBlank()) "Search results" else if (chat.pinned) "Pinned" else "Recent conversations")
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).combinedClickable(
                            onClick = { openChat(chat.id) },
                            onLongClickLabel = "Manage conversation",
                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); manage(chat.id) },
                        ).padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (chat.pinned) Icon(Icons.Outlined.PushPin, "Pinned", Modifier.size(18.dp))
                        Text(chat.title, Modifier.weight(1f).padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (state.activeId == chat.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        ActionIcon(Icons.Outlined.MoreVert, "Manage ${chat.title}", { manage(chat.id) })
                    }
                }
            }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(drawerColor.copy(alpha = 0f), drawerColor, drawerColor)))
                .padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Button(onClick = { openChat(null) }, enabled = !state.generating) {
                    Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New chat")
                }
                val name = state.preferences.localName.trim()
                IconButton(onClick = { go(Destination.Settings) }, modifier = Modifier.size(48.dp)
                    .clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f))
                    .semantics { contentDescription = "Settings" }) {
                    if (name.isEmpty()) Icon(Icons.Outlined.PersonOutline, null)
                    else Text(name.split(Regex("""\s+""")).take(2).joinToString("") { it.take(1).uppercase() })
                }
            }
        }
    }
    }
}
