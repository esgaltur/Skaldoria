package com.skaldoria.canvas.io

import com.skaldoria.canvas.model.CanvasDocument
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.core.io.AtomicFileWriter
import com.skaldoria.platform.DesktopFileDialogs
import com.skaldoria.platform.SkaldoriaFileFilters
import java.io.File
import java.nio.charset.StandardCharsets
import javax.swing.JOptionPane

enum class DirtyDocumentChoice { Save, Discard, Cancel }

/** User interaction required by the document lifecycle, isolated from persistence and state. */
interface CanvasFileDialogs {
    fun chooseSaveFile(suggestedName: String): File?
    fun chooseOpenFile(): File?
    fun confirmDirtyDocument(): DirtyDocumentChoice
    fun showFailure(message: String)
}

/** Durable storage boundary, substitutable in lifecycle tests. */
interface CanvasDocumentStorage {
    fun write(target: File, document: CanvasDocument)
    fun read(source: File): CanvasDocument
}

/**
 * Coordinates new/open/save/close without putting dialogs or filesystem operations in a composable.
 */
class CanvasDocumentController(
    private val dialogs: CanvasFileDialogs = SwingCanvasFileDialogs,
    private val storage: CanvasDocumentStorage = AtomicCanvasDocumentStorage
) : CanvasDocuments {
    override fun requestSave(state: CanvasState) { save(state) }
    override fun requestOpen(state: CanvasState) { open(state) }
    override fun requestNewDocument(state: CanvasState) { newDocument(state) }

    fun save(state: CanvasState): Boolean {
        val target = state.currentFilePath?.let(::File)
            ?: dialogs.chooseSaveFile(suggestedFileName(state.document.title))?.withCanvasExtension()
            ?: return false

        return runCatching {
            storage.write(target, state.document)
            state.markSaved(target.absolutePath)
        }.fold(
            onSuccess = { true },
            onFailure = {
                dialogs.showFailure("Could not save ${target.name}: ${it.message ?: it.javaClass.simpleName}")
                false
            }
        )
    }

    fun open(state: CanvasState): Boolean {
        if (!confirmReplace(state)) return false
        val source = dialogs.chooseOpenFile() ?: return false
        return runCatching { storage.read(source) }.fold(
            onSuccess = {
                state.loadDocument(it, source.absolutePath)
                true
            },
            onFailure = {
                dialogs.showFailure("Could not open ${source.name}: ${it.message ?: it.javaClass.simpleName}")
                false
            }
        )
    }

    fun newDocument(state: CanvasState): Boolean {
        if (!confirmReplace(state)) return false
        state.loadDocument(CanvasDocument())
        return true
    }

    /** True only when the caller may close/replace the current document. */
    override fun confirmReplace(state: CanvasState): Boolean {
        if (!state.isDirty) return true
        return when (dialogs.confirmDirtyDocument()) {
            DirtyDocumentChoice.Save -> save(state)
            DirtyDocumentChoice.Discard -> true
            DirtyDocumentChoice.Cancel -> false
        }
    }

    private fun suggestedFileName(title: String): String {
        val stem = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            .ifBlank { "untitled_canvas" }
        return "$stem.canvas"
    }

    private fun File.withCanvasExtension(): File =
        if (name.endsWith(".canvas", ignoreCase = true)) this else File(parentFile, "$name.canvas")
}

object AtomicCanvasDocumentStorage : CanvasDocumentStorage {
    override fun write(target: File, document: CanvasDocument) =
        AtomicFileWriter.write(target, CanvasSerializer.toJson(document))

    override fun read(source: File): CanvasDocument =
        CanvasSerializer.fromJson(source.readText(StandardCharsets.UTF_8))
}

object SwingCanvasFileDialogs : CanvasFileDialogs {
    override fun chooseSaveFile(suggestedName: String): File? =
        DesktopFileDialogs.chooseSaveFile(
            title = "Save Canvas Document",
            suggestedName = suggestedName,
            filter = SkaldoriaFileFilters.CanvasSave
        )

    override fun chooseOpenFile(): File? =
        DesktopFileDialogs.chooseOpenFile(
            title = "Open Canvas Document",
            filter = SkaldoriaFileFilters.CanvasOpen
        )

    override fun confirmDirtyDocument(): DirtyDocumentChoice = when (
        JOptionPane.showConfirmDialog(
            null,
            "Save changes before continuing?",
            "Unsaved Canvas",
            JOptionPane.YES_NO_CANCEL_OPTION,
            JOptionPane.WARNING_MESSAGE
        )
    ) {
        JOptionPane.YES_OPTION -> DirtyDocumentChoice.Save
        JOptionPane.NO_OPTION -> DirtyDocumentChoice.Discard
        else -> DirtyDocumentChoice.Cancel
    }

    override fun showFailure(message: String) {
        JOptionPane.showMessageDialog(null, message, "Canvas File Error", JOptionPane.ERROR_MESSAGE)
    }
}

actual fun defaultCanvasDocuments(): CanvasDocuments = CanvasDocumentController()
