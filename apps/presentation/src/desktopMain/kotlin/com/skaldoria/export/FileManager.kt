package com.skaldoria.export

import com.skaldoria.core.io.AtomicFileWriter
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

object FileManager {

    fun openFileOrProject(onLoaded: (File) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Open Markdown File or Deck Project", FileDialog.LOAD)
        dialog.setFilenameFilter { _, name ->
            name.endsWith(".md", ignoreCase = true) ||
            name.endsWith(".markdown", ignoreCase = true) ||
            name.endsWith(".mdpres", ignoreCase = true) ||
            name.endsWith(".json", ignoreCase = true)
        }
        dialog.isVisible = true

        val dir = dialog.directory
        val file = dialog.file
        if (dir != null && file != null) {
            val selected = File(dir, file)
            if (selected.exists()) {
                onLoaded(selected)
            }
        }
    }

    fun saveMarkdownFile(currentPath: String?, content: String, onSaved: (String) -> Unit) {
        if (currentPath != null) {
            // COR-17: the deck is published, never written in place, so a failure mid-save
            // cannot leave the author's only copy truncated.
            AtomicFileWriter.write(File(currentPath), content)
            onSaved(currentPath)
            return
        }

        saveAsMarkdownFile(content, onSaved)
    }

    fun saveAsMarkdownFile(content: String, onSaved: (String) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Save Presentation As...", FileDialog.SAVE)
        dialog.file = "presentation.md"
        dialog.isVisible = true

        val dir = dialog.directory
        val file = dialog.file
        if (dir != null && file != null) {
            val target = File(dir, if (file.endsWith(".md")) file else "$file.md")
            AtomicFileWriter.write(target, content)
            onSaved(target.absolutePath)
        }
    }
}
