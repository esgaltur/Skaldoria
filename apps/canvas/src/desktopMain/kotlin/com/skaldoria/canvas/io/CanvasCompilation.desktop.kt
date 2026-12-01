package com.skaldoria.canvas.io

import com.skaldoria.canvas.model.CanvasDocument

actual suspend fun compileCanvas(document: CanvasDocument, presentation: Boolean): String =
    if (presentation) CanvasExporter.exportToPresentationDeck(document) else CanvasExporter.exportToMarkdownDocument(document)
