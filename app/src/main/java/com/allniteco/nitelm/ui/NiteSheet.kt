@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.allniteco.nitelm.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

/** What is left of a swipe when the list reaches its end goes nowhere: the sheet does not move with it. */
private val KeepSwipe = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
}

/**
 * NiteLM's bottom sheet. It has no half-open stop: swiping the list made the sheet jump between that and fully open. It
 * cannot be dragged before it has arrived, as letting go dropped it, and swiping the list never moves it. Dragging it down
 * by its handle, tapping beside it and Back close it.
 */
@Composable
internal fun NiteSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(sheet) {
        snapshotFlow { sheet.currentValue == SheetValue.Expanded && !sheet.isAnimationRunning }.first { it }
        arrived = true
    }
    ModalBottomSheet(onClose, sheetState = sheet, sheetGesturesEnabled = arrived, containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.nestedScroll(KeepSwipe), content = content)
    }
}
