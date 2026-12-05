package com.allniteco.nitelm.ui

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.allniteco.nitelm.core.LegacyRecovery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun LegacyRecoveryPanel(notice: (String) -> Unit) {
    val context = LocalContext.current
    if (!remember(context) { LegacyRecovery.hasData(context) }) return
    val scope = rememberCoroutineScope()
    var vaultConsent by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val includeVault = vaultConsent
        vaultConsent = null
        if (uri != null && includeVault != null) {
            busy = true
            scope.launch {
                try {
                    LegacyRecovery.export(context.applicationContext, uri, includeVault)
                    notice("NiteScan recovery copy saved.")
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    notice("Recovery export could not finish. Original records are preserved. Discard any incomplete destination file.")
                } finally {
                    busy = false
                }
            }
        }
    }
    val unlock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vaultConsent = true
            destination.launch("NiteScan-vault-recovery.zip")
        }
    }
    Section("NiteScan recovery")
    Note("Save a copy of your legacy documents. A vault export requires device authentication and creates a readable ZIP. Choose protected storage.")
    TextButton(enabled = !busy, onClick = {
        vaultConsent = false
        destination.launch("NiteScan-document-recovery.zip")
    }) { Text("Export legacy documents") }
    TextButton(enabled = !busy, onClick = {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        @Suppress("DEPRECATION")
        val prompt = keyguard.createConfirmDeviceCredentialIntent("Unlock NiteScan recovery", "Authorize a readable vault export")
        if (prompt != null) unlock.launch(prompt) else notice("Set a device screen lock before exporting the legacy vault.")
    }) { Text("Unlock and export legacy vault") }
}
