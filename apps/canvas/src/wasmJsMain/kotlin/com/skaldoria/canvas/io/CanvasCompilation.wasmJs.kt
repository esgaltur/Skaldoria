package com.skaldoria.canvas.io

import com.skaldoria.canvas.model.CanvasDocument
import com.skaldoria.work.BrowserSuiteWork
import com.skaldoria.work.CanvasExportRequest
import com.skaldoria.work.SuiteJobs

actual suspend fun compileCanvas(document: CanvasDocument, presentation: Boolean): String =
    BrowserSuiteWork.run(SuiteJobs.canvasExport, CanvasExportRequest(document, presentation))
