package com.skaldoria.canvas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.skaldoria.canvas.state.CanvasPresentation
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.canvas.io.CanvasDocuments
import com.skaldoria.canvas.io.defaultCanvasDocuments
import com.skaldoria.canvas.state.CanvasTool
import com.skaldoria.canvas.ui.CanvasWorkspace
import com.skaldoria.theme.BuiltinThemes
import com.skaldoria.theme.PresentationTheme

@Composable
fun CanvasWindowContent(
    state: CanvasState,
    theme: PresentationTheme,
    onThemeSelected: (PresentationTheme) -> Unit,
    files: CanvasDocuments = defaultCanvasDocuments()
) {
    val colors = if (theme.isDark) {
        darkColorScheme(
            primary = theme.primary,
            secondary = theme.accent,
            background = theme.background,
            surface = theme.surface,
            onBackground = theme.textPrimary,
            onSurface = theme.textPrimary
        )
    } else {
        lightColorScheme(
            primary = theme.primary,
            secondary = theme.accent,
            background = theme.background,
            surface = theme.surface,
            onBackground = theme.textPrimary,
            onSurface = theme.textPrimary
        )
    }

    MaterialTheme(colorScheme = colors) {
        Surface(modifier = Modifier.fillMaxSize(), color = theme.background) {
            CanvasWorkspace(
                state = state,
                theme = theme,
                onThemeSelected = onThemeSelected,
                files = files
            )
        }
    }
}

fun canvasWindowTitle(state: CanvasState): String {
    val dirtyMark = if (state.isDirty) " *" else ""
    return "${state.document.title}$dirtyMark — Skaldoria Canvas ${BuildInfo.DISPLAY_VERSION}"
}

fun CanvasState.handleKeyEvent(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    presentation?.let { return it.handleKey(event.key, onExit = ::stopPresentation) }
    val commandModifier = event.isCtrlPressed || event.isMetaPressed

    return when {
        event.key == Key.F5 && editingNodeId == null -> {
            startPresentation()
            true
        }
        (event.key == Key.Delete || event.key == Key.Backspace) && editingNodeId == null -> {
            when {
                selectedEdgeId != null -> deleteEdge(requireNotNull(selectedEdgeId))
                selectedNodeIds.isNotEmpty() -> deleteSelected()
                else -> return false
            }
            true
        }
        commandModifier && event.key == Key.Z && event.isShiftPressed -> {
            redo()
            true
        }
        commandModifier && event.key == Key.Z -> {
            undo()
            true
        }
        commandModifier && event.key == Key.Y -> {
            redo()
            true
        }
        commandModifier && event.key == Key.A && editingNodeId == null -> {
            selectAll()
            true
        }
        event.key == Key.V && !commandModifier && editingNodeId == null -> {
            selectTool(CanvasTool.Select)
            true
        }
        event.key == Key.C && !commandModifier && editingNodeId == null -> {
            selectTool(CanvasTool.Connect)
            true
        }
        event.key == Key.H && !commandModifier && editingNodeId == null -> {
            selectTool(CanvasTool.Pan)
            true
        }
        event.key == Key.Escape -> {
            cancelConnection()
            clearSelection()
            true
        }
        else -> false
    }
}

/**
 * Presenter keys, matching the deck app and every clicker on the market: a clicker sends
 * Page Down / Page Up. Every key is swallowed while presenting, so a stray Delete cannot edit
 * the board in front of an audience.
 */
fun CanvasPresentation.handleKey(key: Key, onExit: () -> Unit): Boolean {
    when (key) {
        Key.DirectionRight, Key.DirectionDown, Key.PageDown, Key.Spacebar, Key.Enter -> next()
        Key.DirectionLeft, Key.DirectionUp, Key.PageUp, Key.Backspace -> previous()
        Key.MoveHome -> first()
        Key.MoveEnd -> last()
        Key.Escape, Key.F5 -> onExit()
    }
    return true
}
