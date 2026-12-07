package com.skaldoria.canvas.ui

import com.skaldoria.core.io.AtomicFileWriter
import com.skaldoria.platform.DesktopFileDialogs
import com.skaldoria.platform.SkaldoriaFileFilters

actual fun saveCanvasExport(name: String, content: String, onSaved: (String) -> Unit, onFailed: (String) -> Unit) {
    val target = DesktopFileDialogs.chooseSaveFile(
        title = "Export Canvas as Markdown",
        suggestedName = name,
        filter = SkaldoriaFileFilters.Markdown
    ) ?: return
    try { AtomicFileWriter.write(target, content); onSaved(target.name) }
    catch (failure: Exception) { onFailed(failure.message ?: "Save failed") }
}
