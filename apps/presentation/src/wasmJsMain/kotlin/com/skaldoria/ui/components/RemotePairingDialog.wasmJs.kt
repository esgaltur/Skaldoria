package com.skaldoria.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import com.skaldoria.platform.BrowserDocuments
import com.skaldoria.remote.BrowserCompanion
import com.skaldoria.state.PresentationState

@Composable
actual fun RemotePairingDialog(state: PresentationState, onDismiss: () -> Unit) {
    var copyStatus by remember { mutableStateOf<String?>(null) }
    fun copy(label: String, url: String) {
        BrowserDocuments.copy(url, { copyStatus = "$label copied" }, { copyStatus = "Could not copy: $it. Select the link above to copy it manually." })
    }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Phone remote & audience") },
        text = { Column {
            Text("Start a session to connect phones, collect questions, and run live polls.")
            state.remoteServerError?.let { Text(it) }
            if (state.isRemoteServerRunning) {
                OutlinedTextField(BrowserCompanion.presenterUrl(), {}, readOnly = true, label = { Text("Speaker remote") }, singleLine = true)
                TextButton(onClick = { copy("Speaker remote link", BrowserCompanion.presenterUrl()) }) { Text("Copy speaker remote link") }
                OutlinedTextField(state.audienceUrl.orEmpty(), {}, readOnly = true, label = { Text("Audience") }, singleLine = true)
                TextButton(onClick = { copy("Audience link", state.audienceUrl.orEmpty()) }) { Text("Copy audience link") }
            }
            copyStatus?.let { Text(it) }
        } },
        confirmButton = { TextButton(enabled = !state.isRemoteServerStarting, onClick = { state.toggleRemoteServer() }) {
            Text(if (state.isRemoteServerStarting) "Connecting…" else if (state.isRemoteServerRunning) "Stop session" else "Start session")
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}
