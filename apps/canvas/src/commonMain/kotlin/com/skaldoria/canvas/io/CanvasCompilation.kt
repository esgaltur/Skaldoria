package com.skaldoria.canvas.io

import com.skaldoria.canvas.model.CanvasDocument

/** Runs outside UI code; browser implementations dispatch the same compiler to Offthread. */
expect suspend fun compileCanvas(document: CanvasDocument, presentation: Boolean): String
