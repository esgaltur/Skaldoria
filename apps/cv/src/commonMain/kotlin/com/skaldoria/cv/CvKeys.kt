package com.skaldoria.cv

import com.skaldoria.platform.name
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

fun cvWindowTitle(state: CvEditorState): String {
    val fileName = state.currentFile?.name ?: "Untitled CV"
    return "$fileName${if (state.isDirty) " *" else ""} — Skaldoria CV"
}

fun handleCvKeyEvent(
    event: KeyEvent,
    store: CvStore,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onSaveAs: () -> Unit,
    onExportPdf: () -> Unit = {}
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val command = event.isCtrlPressed || event.isMetaPressed
    val shift = event.isShiftPressed
    return when {
        command && shift && event.key == Key.E -> onExportPdf().let { true }
        command && shift && event.key == Key.S -> onSaveAs().let { true }
        command && shift && event.key == Key.O -> store.dispatch(CvEvent.ToggleOutline).let { true }
        command && !shift && event.key == Key.O -> onOpen().let { true }

        // Find and replace — CV-FR-025. Opening searches forward from the caret rather than
        // jumping to match one, so a search starts where the user is looking.
        command && event.key == Key.F -> openFind(store, withReplace = false)
        command && event.key == Key.H -> openFind(store, withReplace = true)
        event.key == Key.Escape && store.findReplace.isOpen ->
            store.findReplace.close().let { true }
        command && !shift && event.key == Key.S -> onSave().let { true }
        command && shift && event.key == Key.Z -> store.dispatch(CvEvent.Redo).let { true }
        command && !shift && event.key == Key.Z -> store.dispatch(CvEvent.Undo).let { true }
        command && event.key == Key.One -> store.dispatch(CvEvent.ViewModeSelected(CvViewMode.Source)).let { true }
        command && event.key == Key.Two -> store.dispatch(CvEvent.ViewModeSelected(CvViewMode.Split)).let { true }
        command && event.key == Key.Three -> store.dispatch(CvEvent.ViewModeSelected(CvViewMode.Preview)).let { true }
        command && event.key in setOf(Key.Plus, Key.Equals, Key.NumPadAdd) ->
            store.dispatch(CvEvent.ZoomIn).let { true }
        command && event.key in setOf(Key.Minus, Key.NumPadSubtract) ->
            store.dispatch(CvEvent.ZoomOut).let { true }
        command && event.key in setOf(Key.Zero, Key.NumPad0) ->
            store.dispatch(CvEvent.ZoomReset).let { true }
        else -> false
    }
}

/**
 * Toggles the find bar and, when it opens, seeds the search from the caret.
 *
 * @return always true: the shortcut is handled either way, and letting Ctrl+F fall through to the
 *   text field would type an "f" into the CV.
 */
private fun openFind(store: CvStore, withReplace: Boolean): Boolean {
    store.findReplace.toggle(withReplace)
    if (store.findReplace.isOpen && store.findReplace.focusFrom(store.state.source.selection.start)) {
        store.dispatch(CvEvent.FindMatchRevealed)
    }
    return true
}

