package com.skaldoria.canvas.io

import com.skaldoria.canvas.model.CanvasDocument
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.platform.BrowserDocuments
import com.skaldoria.platform.SkaldoriaFileFilters
import com.skaldoria.platform.browserFailure
import com.skaldoria.platform.confirmDiscard
import com.skaldoria.work.BrowserSuiteWork
import com.skaldoria.work.SuiteJobs
import kotlinx.coroutines.*

actual fun defaultCanvasDocuments(): CanvasDocuments = BrowserCanvasDocuments()

/** Canvas document lifecycle; the serializer and state transitions are the desktop implementation. */
class BrowserCanvasDocuments : CanvasDocuments {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    override fun requestSave(state: CanvasState) {
        val snapshot = state.document
        BrowserDocuments.chooseSave(state.currentFilePath, "${snapshot.title}.canvas", { destination -> scope.launch {
            try {
                val content = BrowserSuiteWork.run(SuiteJobs.canvasSave, snapshot)
                BrowserDocuments.save(destination.getAbsolutePath(), "${snapshot.title}.canvas", content,
                    onSaved = { if (state.document == snapshot) state.markSaved(it.getAbsolutePath()) }, onError = ::browserFailure)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { browserFailure(failure.message ?: "Could not save canvas") }
        } }, ::browserFailure)
    }
    override fun requestOpen(state: CanvasState) {
        if (!confirmReplace(state)) return
        BrowserDocuments.open(SkaldoriaFileFilters.CanvasOpen, { file, text ->
            scope.launch {
                try { state.loadDocument(BrowserSuiteWork.run(SuiteJobs.canvasRead, text), file.getAbsolutePath()) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { browserFailure(failure.message ?: "Invalid canvas document") }
            }
        }, ::browserFailure)
    }
    override fun requestNewDocument(state: CanvasState) {
        if (!confirmReplace(state)) return
        state.loadDocument(CanvasDocument())
    }
    override fun confirmReplace(state: CanvasState): Boolean = !state.isDirty || confirmDiscard()
    fun dispose() { scope.cancel() }
}
