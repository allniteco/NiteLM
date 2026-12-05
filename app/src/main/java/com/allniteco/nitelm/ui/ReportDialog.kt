package com.allniteco.nitelm.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allniteco.nitelm.BuildConfig
import com.allniteco.nitelm.core.REPORT_EXCERPT_LIMIT
import com.allniteco.nitelm.core.deliverOffensiveReport
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun ReportDialog(response: String, onClose: () -> Unit) {
    val excerpt = remember(response) { response.take(REPORT_EXCERPT_LIMIT).trimEnd { it.isHighSurrogate() } }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var sent by rememberSaveable { mutableStateOf(false) }
    val configured = BuildConfig.REPORT_URL.isNotEmpty()
    AlertDialog(
        onDismissRequest = { if (!sending) onClose() },
        title = { Text("Report AI response") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text("Send the excerpt below and a random report ID to the developer over HTTPS. Review the excerpt for personal information. Your prompt, other messages and profile are never attached separately.")
                if (!configured) Text("Reporting is unavailable in this build.")
                status?.let { Text(it) }
                Text(excerpt)
            }
        },
        confirmButton = {
            if (configured && !sent) TextButton(enabled = !sending, onClick = {
                sending = true
                status = "Sending report…"
                scope.launch {
                    try {
                        deliverOffensiveReport(BuildConfig.REPORT_URL, id, excerpt)
                        sent = true
                        status = "The developer’s server confirmed receipt."
                    } catch (_: IOException) {
                        status = "Receipt could not be confirmed. Reconnect and try again. Retrying uses the same report ID."
                    } finally {
                        sending = false
                    }
                }
            }) { Text("Send report") }
        },
        dismissButton = { TextButton(enabled = !sending, onClick = onClose) { Text(if (sent) "Done" else "Close") } },
    )
}
