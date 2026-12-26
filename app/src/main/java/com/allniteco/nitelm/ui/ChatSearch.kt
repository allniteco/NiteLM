package com.allniteco.nitelm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.core.Conversation
import com.allniteco.nitelm.core.matches
import kotlin.math.roundToInt

/**
 * Reference: the search button in the header grows into the field while the recent chats fade in under it, and shrinks back
 * when it closes. [from] is where that button is; [open] false plays the way back, then calls [closed].
 */
@Composable
internal fun ChatSearch(conversations: List<Conversation>, from: Rect, open: Boolean, reduced: Boolean, openChat: (String) -> Unit, close: () -> Unit, closed: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val way = remember { Animatable(0f) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(open) {
        if (open) { withFrameNanos { }; runCatching { focus.requestFocus() }; keyboard?.show() } else keyboard?.hide()
        val target = if (open) 1f else 0f
        if (reduced) way.snapTo(target) else way.animateTo(target, ChromeSpring)
        if (!open) closed()
    }
    BackHandler(onBack = close)
    val found = remember(conversations, query) {
        conversations.filter { !it.temporary && it.messages.isNotEmpty() && it.matches(query.trim()) }.sortedByDescending { it.updatedAt }
    }
    val fade = Modifier.graphicsLayer { alpha = (way.value / .5f).coerceIn(0f, 1f) }
    val top = WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        Box(fade.fillMaxSize().background(colors.background))
        Column(Modifier.fillMaxSize().windowInsetsPadding(top)) {
            Box(Modifier.fillMaxWidth().height(NiteChrome.headerHeight), contentAlignment = Alignment.CenterStart) {
                Box(fade.padding(start = NiteChrome.headerGutter)) { ChromeAction(NiteIcons.ArrowBack, "Close search", close) }
                Row(
                    Modifier.layout { measurable, constraints ->
                        val p = way.value.coerceIn(0f, 1f)
                        val height = NiteChrome.chromeVisual.roundToPx()
                        val gutter = NiteChrome.headerGutter.toPx()
                        val left = from.left + (gutter + 56.dp.toPx() - from.left) * p
                        val right = from.right + (constraints.maxWidth - gutter - from.right) * p
                        val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed((right - left).roundToInt().coerceAtLeast(0), height))
                        layout(constraints.maxWidth, height) { placeable.place(left.roundToInt(), 0) }
                    }.clip(NiteChrome.capsule).background(chromeSurface()).border(colors.chromeBorder(), NiteChrome.capsule)
                        .padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NiteIcons.Search, null, Modifier.requiredSize(24.dp), tint = colors.onSurface)
                    BasicTextField(
                        query, { query = it }, Modifier.weight(1f).padding(start = 12.dp).focusRequester(focus).semantics { contentDescription = "Search chats" },
                        singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface), cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        decorationBox = { field ->
                            Box(fade, contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) Text("Search", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, softWrap = false)
                                field()
                            }
                        },
                    )
                    if (query.isNotEmpty()) ActionIcon(NiteIcons.Close, "Clear search", { query = "" })
                }
            }
            LazyColumn(
                fade.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp),
            ) {
                item { Text(if (query.isBlank()) "Recents" else "Results", Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant) }
                if (found.isEmpty()) item { Text(if (query.isBlank()) "Your chats will be listed here." else "No chats found", Modifier.padding(12.dp), color = colors.onSurfaceVariant) }
                items(found, key = { it.id }) { chat ->
                    Row(
                        Modifier.fillMaxWidth().clip(NiteChrome.selectedRowShape).clickable { openChat(chat.id) }.heightIn(min = NiteChrome.actionTarget).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(NiteIcons.ChatBubbleOutline, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                        Text(chat.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
