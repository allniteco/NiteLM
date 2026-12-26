package com.allniteco.nitelm.ui

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Distance over which the dimmed rows under the header return to full strength. */
private val DrawerTopEase = 16.dp

/** The New chat, search and profile row over the bottom of the list, with its margin. */
private val DrawerButtonsHeight = 64.dp

/** Distance over which rows disappear above those buttons, so no title is cut off behind them. */
private val DrawerFade = 24.dp

/** The heading [chat] belongs under. A date after [today] (the phone's clock was set back) counts as today. */
internal fun chatSection(chat: Conversation, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(chat.updatedAt).atZone(zone).toLocalDate()
    return when {
        chat.pinned -> "Pinned"
        day >= today -> "Today"
        day == today.minusDays(1) -> "Yesterday"
        else -> "Earlier"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ConversationDrawer(
    state: UiState,
    open: Boolean,
    progress: () -> Float,
    openChat: (String?) -> Unit,
    go: (Destination) -> Unit,
    vm: NiteViewModel,
    manage: (String) -> Unit,
    close: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var bookmarkedOnly by rememberSaveable { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searching, open) {
        if (searching && open) searchFocus.requestFocus()
    }
    val haptics = LocalHapticFeedback.current
    val matches = remember(state.conversations, query, bookmarkedOnly) {
        state.conversations.filter { item -> !item.temporary &&
            (!bookmarkedOnly || item.bookmarked) &&
                item.matches(query)
        }.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAt })
    }
    val today = remember(open, state.conversations) { LocalDate.now() }
    // "See all" sits beside the first date, or beside "Pinned" when every chat is pinned.
    val seeAllAt = matches.indexOfFirst { !it.pinned }.coerceAtLeast(0)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Landscape phones: the header gap would leave no room for the list under the bottom buttons.
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val compact = with(LocalDensity.current) { windowHeight.toDp() } < 480.dp
    var sheetWidth by remember { mutableIntStateOf(0) }
    // No sheet: the reference draws the drawer straight over the blurred app and fades it in from a soft blur.
    Box(
        Modifier.fillMaxSize()
            .pointerInput(rtl) {
                detectTapGestures { if (if (rtl) it.x < size.width - sheetWidth else it.x > sheetWidth) close() }
            }
            .semantics {
                paneTitle = "Navigation"
                dismiss { close(); true }
            },
    ) {
        Column(
            Modifier.widthIn(max = NiteChrome.drawerMaxWidth).fillMaxSize()
                .onSizeChanged { sheetWidth = it.width }
                .graphicsLayer {
                    // Content follows the finger and fades in once the backdrop has blurred. No per-frame blur on
                    // the drawer itself: it costs a full-screen pass every frame and makes the slide stutter.
                    // Never past fully open: a drag beyond it would push the drawer off its edge.
                    val progress = progress().coerceIn(0f, 1f)
                    alpha = ((progress - .15f) / .6f).coerceIn(0f, 1f)
                    translationX = -DrawerTravel.toPx() * (1f - progress) * (if (rtl) -1 else 1)
                }
                // Top and bottom insets are left to the list, which scrolls under both system bars, dimmed there.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp),
        ) {
            // Clears the floating header buttons, which stay under the drawer as in the reference.
            val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            val header = top + if (compact) 8.dp else 56.dp
            val bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
            if (searching) Spacer(Modifier.height(header))
            if (searching) OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp).focusRequester(searchFocus),
                placeholder = { Text("Find a conversation") }, singleLine = true,
                leadingIcon = { Icon(NiteIcons.Search, null) }, shape = NiteChrome.fieldShape, colors = niteFieldColors())
            Box(Modifier.weight(1f)) {
            Box(Modifier.fillMaxSize()) {
            // Rows stay sharp but dim to half under the status bar and header, and are gone before the bottom
            // buttons. No scrim, no edges.
            LazyColumn(Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val h = size.height
                    val under = (DrawerButtonsHeight + bottom).toPx()
                    val dim = if (searching) 0f else header.toPx()
                    val stops = buildList {
                        if (dim > 0f) {
                            add(0f to Color.Black.copy(alpha = .5f))
                            add(dim / h to Color.Black.copy(alpha = .5f))
                            add(((dim + DrawerTopEase.toPx()) / h).coerceAtMost(1f) to Color.Black)
                        } else add(0f to Color.Black)
                        add(((h - under - DrawerFade.toPx()) / h).coerceAtLeast(0f) to Color.Black)
                        add(((h - under) / h).coerceAtLeast(0f) to Color.Transparent)
                        add(1f to Color.Transparent)
                    }.sortedBy { it.first }.toTypedArray()
                    drawRect(Brush.verticalGradient(*stops),
                        blendMode = BlendMode.DstIn)
                },
                contentPadding = PaddingValues(top = if (searching) 8.dp else header + 8.dp, bottom = DrawerButtonsHeight + DrawerFade + bottom)) {
                if (!searching) {
                    item("links") {
                        Column {
                            DrawerLink("Projects", NiteIcons.Folder) { go(Destination.Projects) }
                            DrawerLink("Model Store", NiteIcons.Memory) { go(Destination.Models) }
                        }
                    }
                }
                // Stays while it is on, or the last bookmark removed would leave an empty list and no way back.
                if (bookmarkedOnly || state.conversations.any { it.bookmarked }) item("filters") {
                    FilterChip(bookmarkedOnly, { bookmarkedOnly = !bookmarkedOnly }, { Text("Bookmarked") },
                        Modifier.padding(start = 12.dp, top = 8.dp), shape = NiteChrome.capsule)
                }
                if (matches.isEmpty()) item("empty") {
                    Text("No conversations found", Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(matches, key = { _, chat -> chat.id }) { index, chat ->
                    val section = if (query.isBlank()) chatSection(chat, today) else "Search results"
                    if (index == 0 || (query.isBlank() && section != chatSection(matches[index - 1], today))) {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(section, Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.titleMedium)
                            if (query.isBlank() && index == seeAllAt) TextButton({ go(Destination.History) },
                                Modifier.semantics { contentDescription = "See all conversations" },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Text("See all") }
                        }
                    }
                    val active = state.activeId == chat.id
                    var menu by remember { mutableStateOf(false) }
                    Box {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = NiteChrome.actionTarget)
                            .clip(NiteChrome.selectedRowShape)
                            .background(if (active) selectedChrome() else Color.Transparent)
                            .combinedClickable(
                                onClick = { openChat(chat.id) },
                                onLongClickLabel = "Manage conversation",
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menu = true
                                },
                            ).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Long press opens the chat's menu, as in the reference list; no per-row overflow icon.
                        Text(chat.title, Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ChatMenu(chat, menu, { menu = false }, vm, state.generating, onBranches = { manage(chat.id) })
                    }
                }
            }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 16.dp + bottom),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Button(
                    onClick = { openChat(null) },
                    enabled = !state.generating,
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp),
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
}

@Composable
private fun DrawerLink(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clip(NiteChrome.selectedRowShape).clickable(onClick = onClick).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}
