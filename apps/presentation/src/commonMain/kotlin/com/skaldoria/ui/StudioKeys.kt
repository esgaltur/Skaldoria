package com.skaldoria.ui

import androidx.compose.ui.input.key.*
import com.skaldoria.core.command.AppCommands
import com.skaldoria.core.command.CommandScope
import com.skaldoria.core.presentation.DeckSurface
import com.skaldoria.export.DeckExporter
import com.skaldoria.state.PresentationState
import com.skaldoria.ui.KeyBindings

fun handleStudioKey(event: KeyEvent, state: PresentationState): Boolean {
    when (KeyBindings.resolve(event, CommandScope.STUDIO)) {
        AppCommands.FONT_INCREASE -> state.increaseEditorFontSize()
        AppCommands.FONT_DECREASE -> state.decreaseEditorFontSize()
        AppCommands.FONT_RESET -> state.resetEditorFontSize()
        AppCommands.REDO -> state.redo()
        AppCommands.UNDO -> state.undo()
        AppCommands.OPEN -> state.openFile()
        AppCommands.SAVE_AS -> state.saveAsFile()
        AppCommands.SAVE -> state.saveFile()
        AppCommands.EXPORT -> DeckExporter.exportPdf(state, {}, state::reportError)
        AppCommands.COMMAND_PALETTE -> state.commandPalette.toggle(DeckSurface.Studio)
        AppCommands.FORMAT_BOLD -> state.formatSelection("**")
        AppCommands.FORMAT_ITALIC -> state.formatSelection("_")
        AppCommands.FORMAT_LINK -> state.formatSelection("[", "]()")
        AppCommands.FIND -> state.toggleFind(withReplace = false)
        AppCommands.REPLACE -> state.toggleFind(withReplace = true)
        AppCommands.FIND_NEXT -> state.repeatFindNext()
        AppCommands.FIND_PREVIOUS -> state.repeatFindPrevious()
        AppCommands.PRESENT -> state.startPresenting()
        else -> {
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && state.isFindOpen) state.closeFind()
            else return false
        }
    }
    return true
}
