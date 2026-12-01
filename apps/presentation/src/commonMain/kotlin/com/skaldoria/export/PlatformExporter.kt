package com.skaldoria.export

import com.skaldoria.platform.LocalFile
import com.skaldoria.state.PresentationState

expect object DeckExporter {
    fun exportPdf(state: PresentationState, onSaved: (LocalFile) -> Unit, onFailed: (String) -> Unit)
    fun exportImageBundleZip(state: PresentationState, onSaved: (LocalFile) -> Unit, onFailed: (String) -> Unit)
}
