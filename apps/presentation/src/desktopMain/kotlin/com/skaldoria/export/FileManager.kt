package com.skaldoria.export

import com.skaldoria.core.io.AtomicFileWriter
import com.skaldoria.platform.DesktopFileDialogs
import com.skaldoria.platform.SkaldoriaFileFilters
import java.io.File

object FileManager {

    fun openFileOrProject(onLoaded: (File) -> Unit) {
        val selected = DesktopFileDialogs.chooseOpenFile(
            title = "Open Markdown File or Deck Project",
            filter = SkaldoriaFileFilters.StudioOpen
        )
        if (selected != null && selected.exists()) {
            onLoaded(selected)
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
        val target = DesktopFileDialogs.chooseSaveFile(
            title = "Save Presentation As...",
            suggestedName = "presentation.md",
            filter = SkaldoriaFileFilters.Markdown
        ) ?: return
        AtomicFileWriter.write(target, content)
        onSaved(target.absolutePath)
    }
}
