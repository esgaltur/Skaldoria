package com.skaldoria.canvas.ui

import com.skaldoria.platform.BrowserDocuments
import com.skaldoria.platform.name

actual fun saveCanvasExport(name: String, content: String, onSaved: (String) -> Unit, onFailed: (String) -> Unit) {
    BrowserDocuments.save(null, name, content, { onSaved(it.name) }, onFailed)
}
