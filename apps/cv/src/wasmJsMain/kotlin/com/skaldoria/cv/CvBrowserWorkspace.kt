package com.skaldoria.cv
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onKeyEvent
@Composable
fun BrowserCvWorkspace(store: CvStore) {
    val scope = rememberCoroutineScope()
    val files = remember(store) { BrowserCvDocuments(store, scope) }
    Box(Modifier.fillMaxSize().onKeyEvent { handleCvKeyEvent(it, store, files::open, { files.save() }, { files.save(true) }, files::exportPdf) }) {
        CvEditor(store, files::open, { files.save() }, { files.save(true) }, files::exportPdf)
        (store.state.errorMessage ?: store.state.exportNotice)?.let { message ->
            fun dismiss() { store.dispatch(CvEvent.ErrorDismissed); store.dispatch(CvEvent.NoticeDismissed) }
            AlertDialog(onDismissRequest = ::dismiss, title = { Text(if (store.state.errorMessage != null) "Operation failed" else "PDF exported") },
                text = { Text(message) }, confirmButton = { TextButton(onClick = ::dismiss) { Text("Close") } })
        }
    }
}

