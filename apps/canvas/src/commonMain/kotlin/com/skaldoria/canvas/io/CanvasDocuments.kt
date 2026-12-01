package com.skaldoria.canvas.io
import com.skaldoria.canvas.state.CanvasState
interface CanvasDocuments {
    fun requestSave(state: CanvasState)
    fun requestOpen(state: CanvasState)
    fun requestNewDocument(state: CanvasState)
    fun confirmReplace(state: CanvasState): Boolean
}
expect fun defaultCanvasDocuments(): CanvasDocuments
