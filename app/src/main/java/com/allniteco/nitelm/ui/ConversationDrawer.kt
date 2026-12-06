package com.allniteco.nitelm.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.*
import dev.chrisbanes.haze.HazeState

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ConversationDrawer(
    state: UiState,
    drawer: DrawerState,
    openChat: (String?) -> Unit,
    go: (Destination) -> Unit,
    manage: (String) -> Unit,
    close: () -> Unit,
    backdrop: HazeState?,
    onWidthChanged: (Int) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var bookmarkedOnly by rememberSaveable { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searching, drawer.isOpen) {
        if (searching && drawer.isOpen) searchFocus.requestFocus()
    }
    LaunchedEffect(drawer.currentValue, drawer.targetValue) {
        if (drawer.currentValue == DrawerValue.Closed && drawer.targetValue == DrawerValue.Closed) {
            searching = false
            query = ""
        }
    }
    val haptics = LocalHapticFeedback.current
    val matches = remember(state.conversations, query, bookmarkedOnly) {
        state.conversations.filter { item ->
            (!bookmarkedOnly || item.bookmarked) &&
                (item.title.contains(query, true) || item.messages.any { it.text.contains(query, true) })
        }.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAt })
    }
    val drawerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
    val sheetModifier = Modifier.widthIn(max = NiteChrome.drawerMaxWidth).fillMaxWidth()
        .onSizeChanged { onWidthChanged(it.width) }
        .clip(shape)
        .then(if (backdrop == null) Modifier else Modifier.frostedDrawer(backdrop, drawerColor, MaterialTheme.colorScheme.background))
        .semantics { if (drawer.isClosed) hideFromAccessibility() }
    val container = if (backdrop == null) drawerColor else Color.Transparent
    val content: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 24.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("NiteLM", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium)
                ActionIcon(NiteIcons.Close, "Close navigation", close)
            }
            if (searching) OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp).focusRequester(searchFocus),
                placeholder = { Text("Find a conversation") }, singleLine = true,
                leadingIcon = { Icon(NiteIcons.Search, null) },
                shape = RoundedCornerShape(24.dp),
            )
            Box(Modifier.weight(1f)) {
            Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 56.dp)) {
                if (!searching) {
                    item("links") {
                        Column {
                            DrawerLink("All conversations", NiteIcons.History, emphasized = true) { go(Destination.History) }
                            DrawerLink("Projects", NiteIcons.Folder, emphasized = true) { go(Destination.Projects) }
                            DrawerLink("Model Store", NiteIcons.Memory, emphasized = true) { go(Destination.Models) }
                            DrawerLink("Intelligence", NiteIcons.Tune) { go(Destination.Intelligence) }
                            DrawerLink("Customize appearance", NiteIcons.Palette) { go(Destination.Appearance) }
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
                        Section(if (query.isNotBlank()) "Search results" else if (chat.pinned) "Pinned" else "Chats")
                    }
                    val active = state.activeId == chat.id
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = NiteChrome.actionTarget)
                            .clip(NiteChrome.selectedRowShape)
                            .background(if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .combinedClickable(
                                onClick = { openChat(chat.id) },
                                onLongClickLabel = "Manage conversation",
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    manage(chat.id)
                                },
                            ).padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (chat.pinned) Icon(NiteIcons.PushPin, "Pinned", Modifier.size(18.dp))
                        Text(chat.title, Modifier.weight(1f).padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface)
                        ActionIcon(NiteIcons.MoreVert, "Manage ${chat.title}", { manage(chat.id) })
                    }
                }
            }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, drawerColor.copy(alpha = .72f)))), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Button(
                    onClick = { openChat(null) },
                    enabled = !state.generating,
                    shape = NiteChrome.capsule,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onSurface,
                        contentColor = MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Icon(NiteIcons.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New chat")
                }
                Row(
                    modifier = Modifier.clip(NiteChrome.capsule).background(chromeSurface())
                        .border(MaterialTheme.colorScheme.chromeBorder(), NiteChrome.capsule),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = {
                        searching = !searching
                        if (!searching) query = ""
                    }) {
                        Icon(if (searching) NiteIcons.Close else NiteIcons.Search,
                            if (searching) "Close search" else "Search drawer")
                    }
                    IconButton(onClick = { go(Destination.Settings) },
                        modifier = Modifier.semantics { contentDescription = "Settings" }) {
                        val name = state.preferences.localName.trim()
                        if (name.isEmpty()) Icon(NiteIcons.PersonOutline, null)
                        else Text(name.split(Regex("""\s+""")).take(2).joinToString("") { it.take(1).uppercase() })
                    }
                }
            }
        }
    }
    }
    if (state.preferences.reducedMotion) {
        ModalDrawerSheet(modifier = sheetModifier, drawerShape = shape,
            drawerContainerColor = container, drawerTonalElevation = 0.dp, content = content)
    } else {
        ModalDrawerSheet(drawerState = drawer, modifier = sheetModifier, drawerShape = shape,
            drawerContainerColor = container, drawerTonalElevation = 0.dp, content = content)
    }
}

@Composable
private fun DrawerLink(
    title: String,
    icon: ImageVector,
    emphasized: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (emphasized) 56.dp else 48.dp)
            .clickable(onClick = onClick).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(NiteChrome.actionIcon), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = if (emphasized) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge)
    }
}
