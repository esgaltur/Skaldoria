package com.skaldoria.cv

import com.skaldoria.cv.core.pdf.CvPdfPalette
import com.skaldoria.platform.*
import com.skaldoria.work.BrowserSuiteWork
import com.skaldoria.work.CvPdfRequest
import com.skaldoria.work.SuiteJobs
import kotlinx.coroutines.*

class BrowserCvDocuments(private val store: CvStore, private val scope: CoroutineScope) {
    private fun fail(message: String) = store.dispatch(CvEvent.FailureReported(message))
    fun open() {
        if (store.state.isDirty && !confirmDiscard()) return
        BrowserDocuments.open(SkaldoriaFileFilters.Markdown, { file, source -> store.dispatch(CvEvent.DocumentOpened(file, source)) }, ::fail)
    }
    fun save(saveAs: Boolean = false) {
        val state = store.state
        val snapshot = state.source.text
        BrowserDocuments.save(if (saveAs) null else state.currentFile?.absolutePath, state.currentFile?.name ?: "cv.md", snapshot,
            onSaved = { file ->
                if (store.state.source.text == snapshot) store.dispatch(CvEvent.DocumentSaved(file))
            },
            onError = ::fail
        )
    }
    fun exportPdf() {
        val state = store.state
        scope.launch {
            try {
                val preview = resolveCvLayout(state.document, state.templateId, state.themeId, state.fontId)
                val font = CvFontProgram.load(state.fontId)
                val theme = preview.theme
                val bytes = BrowserSuiteWork.run(SuiteJobs.cvPdf, CvPdfRequest(preview.resolved, preview.template,
                    font.regular, font.italic, CvPdfPalette(theme.primaryText.rgb(), theme.secondaryText.rgb(), theme.accent.rgb(), theme.divider.rgb())))
                val name = (state.currentFile?.nameWithoutExtension ?: "cv") + ".pdf"
                BrowserDocuments.downloadBytes(name, bytes, "application/pdf")
                store.dispatch(CvEvent.PdfExported(CvExportResult(LocalFile(name), preview.resolved.pageCount, font.notice)))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { fail("PDF export failed: ${failure.message}") }
        }
    }
    private fun androidx.compose.ui.graphics.Color.rgb(): Int =
        ((red * 255).toInt() shl 16) or ((green * 255).toInt() shl 8) or (blue * 255).toInt()
}
