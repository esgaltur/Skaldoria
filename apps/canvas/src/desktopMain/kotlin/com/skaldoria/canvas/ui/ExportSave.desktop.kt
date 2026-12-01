package com.skaldoria.canvas.ui
import com.skaldoria.core.io.AtomicFileWriter
import java.io.File
import javax.swing.JFileChooser
actual fun saveCanvasExport(name: String, content: String, onSaved: (String) -> Unit, onFailed: (String) -> Unit) {
    val chooser = JFileChooser().apply { selectedFile = File(name) }
    if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return
    val selected = chooser.selectedFile
    val target = if (selected.extension.equals("md", true)) selected else File(selected.parentFile, selected.name + ".md")
    try { AtomicFileWriter.write(target, content); onSaved(target.name) }
    catch (failure: Exception) { onFailed(failure.message ?: "Save failed") }
}
