@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
package com.skaldoria.work

import com.esgaltur.offthread.Job
import com.esgaltur.offthread.jobRegistry
import com.skaldoria.canvas.io.CanvasExporter
import com.skaldoria.canvas.io.CanvasSerializer
import com.skaldoria.canvas.model.CanvasDocument
import com.skaldoria.cv.core.CvTemplateLayout
import com.skaldoria.cv.core.layout.CvResolvedLayout
import com.skaldoria.cv.core.pdf.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ByteArraySerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.cbor.Cbor

/** Resolved geometry crosses the worker boundary; PDF generation never paginates a second time. */
@Serializable
data class CvPdfRequest(
    val layout: CvResolvedLayout,
    val template: CvTemplateLayout,
    val regular: ByteArray,
    val italic: ByteArray?,
    val palette: CvPdfPalette
)

@Serializable
data class CanvasExportRequest(val document: CanvasDocument, val presentation: Boolean)

object SuiteJobs {
    val cvPdf = Job.binary("CV_PDF", Cbor, CvPdfRequest.serializer(), ByteArraySerializer())
    val canvasRead = Job.binary("CANVAS_READ", Cbor, String.serializer(), CanvasDocument.serializer())
    val canvasSave = Job.binary("CANVAS_SAVE", Cbor, CanvasDocument.serializer(), String.serializer())
    val canvasExport = Job.binary("CANVAS_EXPORT", Cbor, CanvasExportRequest.serializer(), String.serializer())
    val required = setOf(cvPdf.name, canvasRead.name, canvasSave.name, canvasExport.name)
}

val suiteJobRegistry = jobRegistry {
    register(SuiteJobs.cvPdf) { request ->
        progress(0, 1)
        CvPdfRenderer.render(request.layout, request.template,
            CvPdfFonts(TrueTypeFont.parse(request.regular), request.italic?.let(TrueTypeFont::parse)), request.palette)
            .also { progress(1, 1) }
    }
    register(SuiteJobs.canvasRead) { CanvasSerializer.fromJson(it) }
    register(SuiteJobs.canvasSave) { CanvasSerializer.toJson(it) }
    register(SuiteJobs.canvasExport) {
        if (it.presentation) CanvasExporter.exportToPresentationDeck(it.document) else CanvasExporter.exportToMarkdownDocument(it.document)
    }
}
