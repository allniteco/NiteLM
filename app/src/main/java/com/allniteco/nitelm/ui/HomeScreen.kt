package com.allniteco.nitelm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.R
import com.allniteco.nitelm.core.Destination
import com.allniteco.nitelm.core.UiState

private val HomeDockHeight = 54.dp
private val HomeDockBottomGap = 8.dp
internal val HomeDockClearance = HomeDockHeight + HomeDockBottomGap + 10.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyHome(
    state: UiState,
    modifier: Modifier,
    onMode: () -> Unit,
    go: (Destination) -> Unit,
) {
    val name = state.preferences.localName.trim()
    BoxWithConstraints(modifier) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (name.isEmpty()) stringResource(R.string.home_welcome)
                else stringResource(R.string.home_greeting_name, name),
                Modifier.semantics { heading() }.testTag("home-greeting"),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Normal, textDirection = TextDirection.Content,
                ),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.home_prompt),
                Modifier.testTag("home-prompt"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal, textDirection = TextDirection.Content,
                ),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.Center,
            ) {
                TextButton(onClick = onMode, modifier = Modifier.heightIn(min = NiteChrome.actionTarget)) {
                    Icon(NiteIcons.Tune, "Choose mode", Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(state.model?.name ?: state.preferences.mode.name, textAlign = TextAlign.Center)
                }
                if (state.model == null) {
                    val installed = state.models.isNotEmpty()
                    TextButton(
                        onClick = { go(if (installed) Destination.Installed else Destination.Models) },
                        modifier = Modifier.heightIn(min = NiteChrome.actionTarget),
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
        HomeDockItem(Destination.Settings, current, R.string.home_more_tab, NiteIcons.MoreHorizontal, onDestination, Modifier.weight(1f))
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
    val ink = if (selected) colors.onSurface else colors.onSurfaceVariant
    Box(
        modifier.heightIn(min = HomeDockHeight).clip(NiteChrome.capsule)
            .selectable(selected = selected, role = Role.Tab, onClick = { onDestination(destination) }),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(min = 72.dp).heightIn(min = HomeDockHeight).clip(NiteChrome.capsule)
                .background(if (selected) colors.surfaceContainer else Color.Transparent)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, null, Modifier.size(NiteChrome.actionIcon), tint = ink)
            Text(stringResource(label), color = ink, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}
