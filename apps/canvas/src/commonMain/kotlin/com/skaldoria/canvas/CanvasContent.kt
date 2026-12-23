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

private const val NUDGE_STEP_PX = 10f
private const val NUDGE_SHIFT_STEP_PX = 40f

fun CanvasState.handleKeyEvent(event: KeyEvent): Boolean {
    val isKeyDown = when (event.type) {
        KeyEventType.KeyDown -> true
        KeyEventType.KeyUp -> false
        else -> return false
    }
    return handleShortcutKey(
        key = event.key,
        isKeyDown = isKeyDown,
        isCommand = event.isCtrlPressed || event.isMetaPressed,
        isShift = event.isShiftPressed
    )
}

/**
 * Single source of truth for Canvas board keyboard shortcuts across Desktop and Web.
 */
fun CanvasState.handleShortcutKey(
    key: Key,
    isKeyDown: Boolean,
    isCommand: Boolean,
    isShift: Boolean
): Boolean {
    presentation?.let {
        if (!isKeyDown) return false
        return it.handleKey(key, onExit = ::stopPresentation)
    }

    // Spacebar hold switches temporarily to Pan mode while not editing text.
    if (key == Key.Spacebar && !isTextEditing) {
        return if (isKeyDown) {
            if (!isCommand) {
                updateSpacePanning(true)
                true
            } else false
        } else {
            if (isSpacePanning) {
                updateSpacePanning(false)
                true
            } else false
        }
    }

    if (!isKeyDown) return false

    return when {
        key == Key.F5 && !isTextEditing -> {
            startPresentation()
            true
        }
        (key == Key.Delete || key == Key.Backspace) && !isTextEditing -> {
            when {
                selectedEdgeId != null -> deleteEdge(requireNotNull(selectedEdgeId))
                selectedNodeIds.isNotEmpty() -> deleteSelected()
                else -> return false
            }
            true
        }
        isCommand && key == Key.Z && isShift && !isTextEditing -> {
            redo()
            true
        }
        isCommand && key == Key.Z && !isTextEditing -> {
            undo()
            true
        }
        isCommand && key == Key.Y && !isTextEditing -> {
            redo()
            true
        }
        isCommand && key == Key.A && !isTextEditing -> {
            selectAll()
            true
        }
        isCommand && key == Key.D && !isTextEditing && selectedNodeIds.isNotEmpty() -> {
            duplicateSelected()
            true
        }
        isCommand && (key == Key.Equals || key == Key.Plus) && !isTextEditing -> {
            zoomAtViewportCenter(1.25f)
            true
        }
        isCommand && key == Key.Minus && !isTextEditing -> {
            zoomAtViewportCenter(0.8f)
            true
        }
        isCommand && key == Key.Zero && !isTextEditing -> {
            resetViewport()
            true
        }
        !isCommand && !isTextEditing && selectedNodeIds.isNotEmpty() &&
            key in setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown) -> {
            val step = if (isShift) NUDGE_SHIFT_STEP_PX else NUDGE_STEP_PX
            val delta = when (key) {
                Key.DirectionLeft -> com.skaldoria.canvas.model.CanvasPoint(-step, 0f)
                Key.DirectionRight -> com.skaldoria.canvas.model.CanvasPoint(step, 0f)
                Key.DirectionUp -> com.skaldoria.canvas.model.CanvasPoint(0f, -step)
                Key.DirectionDown -> com.skaldoria.canvas.model.CanvasPoint(0f, step)
                else -> com.skaldoria.canvas.model.CanvasPoint.Zero
            }
            nudgeSelectedNodes(delta)
            true
        }
        key == Key.Enter && !isCommand && !isTextEditing && selectedNodeIds.size == 1 -> {
            editingNodeId = selectedNodeIds.first()
            true
        }
        key == Key.V && !isCommand && !isTextEditing -> {
            selectTool(CanvasTool.Select)
            true
        }
        key == Key.C && !isCommand && !isTextEditing -> {
            selectTool(CanvasTool.Connect)
            true
        }
        key == Key.H && !isCommand && !isTextEditing -> {
            selectTool(CanvasTool.Pan)
            true
        }
        key == Key.Escape -> {
            when {
                sourceDrawerNodeId != null -> closeSourceDrawer()
                editingNodeId != null -> editingNodeId = null
                connectingSourceNodeId != null -> cancelConnection()
                else -> clearSelection()
            }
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
