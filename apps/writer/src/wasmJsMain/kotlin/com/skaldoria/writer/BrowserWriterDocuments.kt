package com.skaldoria.writer

import com.skaldoria.platform.*

class BrowserWriterDocuments(private val state: WriterState) {
    fun open() {
        if (state.isDirty && !confirmDiscard()) return
        BrowserDocuments.open(SkaldoriaFileFilters.WriterOpen, state::load, state::reportError)
    }
    fun save() {
        val snapshot = state.text
        BrowserDocuments.save(state.currentFile?.absolutePath, state.currentFile?.name ?: "document.md", snapshot,
            onSaved = { file ->
                // Typing while a picker is open must not mark newer text as saved.
                if (state.text == snapshot) state.markSaved(file)
            }, onError = state::reportError)
    }
}
