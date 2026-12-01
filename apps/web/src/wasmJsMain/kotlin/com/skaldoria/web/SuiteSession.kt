package com.skaldoria.web

import androidx.compose.runtime.*
import com.skaldoria.canvas.io.BrowserCanvasDocuments
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.cv.*
import com.skaldoria.platform.*
import com.skaldoria.state.PresentationState
import com.skaldoria.work.BrowserSuiteWork
import com.skaldoria.work.SuiteJobs
import com.skaldoria.writer.BrowserWriterDocuments
import com.skaldoria.writer.WriterState
import kotlinx.coroutines.*

/** Document lifetimes belong to the suite, so routing never discards another tool's work. */
class SuiteSession {
    val studio = PresentationState().apply {
        restoreUiPreferences()
        BrowserDocuments.draft("studio")?.let(::restoreDraft) ?: openSampleDeck()
    }
    val writer = WriterState(BrowserDocuments.draft("writer") ?: WriterState.STARTER_MARKDOWN)
    val writerFiles = BrowserWriterDocuments(writer)
    val canvas = CanvasState()
    val canvasFiles = BrowserCanvasDocuments()
    var canvasInitialized by mutableStateOf(false)
        private set
    var cv by mutableStateOf<CvStore?>(null)
        private set
    var error by mutableStateOf<String?>(null)
    suspend fun initializeCanvas() {
        val source = BrowserDocuments.draft("canvas")
        try { if (source != null) canvas.loadDocument(BrowserSuiteWork.run(SuiteJobs.canvasRead, source)) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = "Canvas draft could not be restored: ${failure.message}" }
        finally { canvasInitialized = true }
    }
    suspend fun initializeCv() {
        if (cv != null) return
        try {
            CvFontProgram.initialize()
            CvExamples.initialize()
            cv = CvStore(BrowserDocuments.draft("cv") ?: CvExamples.softwareEngineer())
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = "CV could not load: ${failure.message}" }
    }
    fun dispose() { studio.dispose(); canvasFiles.dispose() }
}

/** Independent autosave effects are tied to documents, not the currently selected route. */
@Composable
fun PersistSuiteDrafts(session: SuiteSession) {
    LaunchedEffect(session.writer.text) {
        delay(400); BrowserDocuments.autosave("writer", session.writer.text)
    }
    LaunchedEffect(session.canvas.document, session.canvasInitialized) {
        if (!session.canvasInitialized) return@LaunchedEffect
        val snapshot = session.canvas.document
        delay(500)
        try {
            val json = BrowserSuiteWork.run(SuiteJobs.canvasSave, snapshot)
            BrowserDocuments.autosave("canvas", json)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { session.error = "Canvas draft could not be saved: ${failure.message}" }
    }
    LaunchedEffect(session.cv?.state?.source?.text) {
        val store = session.cv ?: return@LaunchedEffect
        delay(400); BrowserDocuments.autosave("cv", store.state.source.text)
    }
}
