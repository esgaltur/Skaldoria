package com.skaldoria.writer

import com.skaldoria.platform.name
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

fun writerWindowTitle(state: WriterState): String {
    val name = state.currentFile?.name ?: "Untitled Document"
    val dirtyMark = if (state.isDirty) " *" else ""
    return "$name$dirtyMark — Skaldoria Writer"
}

fun WriterState.handleWindowKeyEvent(
    event: KeyEvent,
    onOpen: () -> Unit,
    onSave: () -> Unit
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val commandModifier = event.isCtrlPressed || event.isMetaPressed
    return when {
        commandModifier && event.key == Key.B && viewMode != ViewMode.Preview -> {
            applyFormat(WriterFormat.Bold)
            true
        }
        commandModifier && event.key == Key.I && viewMode != ViewMode.Preview -> {
            applyFormat(WriterFormat.Italic)
            true
        }
        commandModifier && event.key == Key.S -> {
            onSave()
            true
        }
        commandModifier && event.key == Key.O -> {
            onOpen()
            true
        }
        event.key == Key.F11 -> {
            toggleFocusMode()
            true
        }
        event.key == Key.Escape && isFocusMode -> {
            updateFocusMode(false)
            true
        }
        else -> false
    }
}

