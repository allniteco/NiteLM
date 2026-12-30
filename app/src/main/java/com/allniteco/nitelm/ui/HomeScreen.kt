package com.allniteco.nitelm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import java.util.Calendar
import kotlin.random.Random
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.R
import com.allniteco.nitelm.core.Destination
import com.allniteco.nitelm.core.UiState

private val HomeDockHeight = 54.dp
private val HomeDockBottomGap = 0.dp
internal val HomeDockClearance = HomeDockHeight + HomeDockBottomGap + 10.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyHome(
    state: UiState,
    modifier: Modifier,
    onMode: () -> Unit,
    go: (Destination) -> Unit,
    onDeepSearch: () -> Unit,
    motion: TemporaryMotion,
    typing: Boolean = false,
    caret: () -> Offset? = { null },
) {
    val name = state.preferences.localName.trim()
    // Picked once per visit, so the text changes with each entry and the time of day but not on recomposition.
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val pick = remember { Random.nextInt(Int.MAX_VALUE) }
    val (greetingRes, linesRes) = when (hour) {
        in 5..11 -> R.string.home_greeting_morning to R.array.home_lines_morning
        in 12..16 -> R.string.home_greeting_afternoon to R.array.home_lines_afternoon
        in 17..21 -> R.string.home_greeting_evening to R.array.home_lines_evening
        else -> R.string.home_greeting_night to R.array.home_lines_night
    }
    val greeting = stringResource(greetingRes)
    val lines = stringArrayResource(linesRes)
    val temporary = state.active?.temporary ?: state.temporary
    // Where a finger is on the home screen, so the bot's eyes can follow it; observed without consuming touches.
    var finger by remember { mutableStateOf<Offset?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier.onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                finger = event.changes.firstOrNull { it.pressed }?.let { origin + it.position }
            }
        }
    }) {
        val greets by remember { derivedStateOf { motion.progress.value < 1f } }
        val notes by remember { derivedStateOf { motion.progress.value > 0f } }
        if (notes) Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 24.dp)
            .then(if (temporary) Modifier else Modifier.clearAndSetSemantics { }), Arrangement.Center, Alignment.CenterHorizontally) {
            TemporaryNote(motion, { go(Destination.Privacy) })
        }
        if (greets) Column(
            Modifier.fillMaxWidth().graphicsLayer { alpha = 1f - motion.part(0f, .25f) }
                .then(if (temporary) Modifier.clearAndSetSemantics { } else Modifier).verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PeekBot(
                // Required: no keyboard, window or text size may make it smaller.
                Modifier.requiredSize(180.dp, 160.dp),
                when {
                    state.modelBusy -> BotActivity.LoadingModel
                    typing -> BotActivity.Typing
                    else -> BotActivity.Idle
                },
                state.preferences.reducedMotion,
                caret = caret,
            ) { finger }
            Spacer(Modifier.height(14.dp))
            Text(
                if (name.isEmpty()) greeting else stringResource(R.string.home_greeting_name, greeting, name),
                Modifier.launchReveal().semantics { heading() }.testTag("home-greeting"),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal, textDirection = TextDirection.Content,
                ),
                textAlign = TextAlign.Center,
            )
            Text(
                lines[pick % lines.size],
                Modifier.launchReveal().testTag("home-prompt"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal, textDirection = TextDirection.Content,
                ),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            FlowRow(
                Modifier.launchReveal(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.Center,
            ) {
                TextButton(onClick = onMode, modifier = Modifier.heightIn(min = NiteChrome.actionTarget),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                    Icon(NiteIcons.Tune, "Choose mode", Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(state.model?.name ?: state.preferences.mode.name, textAlign = TextAlign.Center)
                }
                // It needs a model to write the answer; until there is one, "Get a model" stands here.
                if (state.models.isNotEmpty()) TextButton(onClick = onDeepSearch,
                    modifier = Modifier.heightIn(min = NiteChrome.actionTarget).semantics { stateDescription = if (state.deep) "On" else "Off" },
                    colors = ButtonDefaults.textButtonColors(contentColor = if (state.deep) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)) {
                    Icon(NiteIcons.Search, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Deep search")
                }
                // The remembered model loads by itself; its progress shows here instead of a button.
                if (state.model == null && state.modelBusy) Text(state.runtime.label,
                    Modifier.heightIn(min = NiteChrome.actionTarget).wrapContentHeight(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (state.model == null) {
                    val installed = state.models.isNotEmpty()
                    TextButton(
                        onClick = { go(if (installed) Destination.Installed else Destination.Models) },
                        modifier = Modifier.heightIn(min = NiteChrome.actionTarget),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                    ) {
                        Text(stringResource(if (installed) R.string.home_activate_model else R.string.home_get_model))
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeDock(
    current: Destination,
    onDestination: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = 16.dp)
            .padding(bottom = HomeDockBottomGap).selectableGroup().testTag("home-dock"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeDockItem(Destination.Chat, current, R.string.home_tab, NiteIcons.Home, onDestination, Modifier.weight(1f))
        HomeDockItem(Destination.Models, current, R.string.home_models_tab, NiteIcons.Memory, onDestination, Modifier.weight(1f))
        HomeDockItem(Destination.Settings, current, R.string.home_more_tab, NiteIcons.Apps, onDestination, Modifier.weight(1f))
    }
}

@Composable
private fun HomeDockItem(
    destination: Destination,
    current: Destination,
    label: Int,
    icon: ImageVector,
    onDestination: (Destination) -> Unit,
    modifier: Modifier,
) {
    val selected = current == destination
    val colors = MaterialTheme.colorScheme
    val name = stringResource(label)
    // Icon-only tab with a 70x46 dp pill behind the selected icon, as measured on the reference device.
    Box(
        modifier.heightIn(min = HomeDockHeight).clip(NiteChrome.capsule)
            // Reference: no ripple; the pill alone marks the tab, so a tap doesn't flash two highlights.
            .selectable(selected = selected, interactionSource = null, indication = null, role = Role.Tab,
                onClick = { onDestination(destination) })
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(70.dp, 46.dp).clip(NiteChrome.capsule)
                .background(if (selected) selectedChrome() else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (selected) colors.onSurface else colors.onSurfaceVariant)
        }
    }
}
