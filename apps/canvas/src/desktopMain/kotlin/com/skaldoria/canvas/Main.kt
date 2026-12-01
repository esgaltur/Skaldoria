package com.skaldoria.canvas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.skaldoria.canvas.state.CanvasPresentation
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.canvas.io.CanvasDocumentController
import com.skaldoria.canvas.state.CanvasTool
import com.skaldoria.canvas.ui.CanvasWorkspace
import com.skaldoria.shared.ui.util.loadClasspathPainter
import com.skaldoria.theme.BuiltinThemes
import com.skaldoria.theme.PresentationTheme

fun main() = application {
    val state = remember { CanvasState() }
    val files = remember { CanvasDocumentController() }
    var theme by remember { mutableStateOf(BuiltinThemes.SkaldoriaDark) }
    val appIcon = remember { loadClasspathPainter("icons/canvas.png") }
    val windowTitle = canvasWindowTitle(state)
    val windowState = remember {
        WindowState(
            width = 1280.dp,
            height = 820.dp,
            position = WindowPosition(Alignment.Center)
        )
    }

    // Full screen for the length of a presentation, then back to whatever the user had.
    val presenting = state.presentation != null
    var placementBeforePresenting by remember { mutableStateOf(windowState.placement) }
    LaunchedEffect(presenting) {
        if (presenting) {
            placementBeforePresenting = windowState.placement
            windowState.placement = WindowPlacement.Fullscreen
        } else {
            windowState.placement = placementBeforePresenting
        }
    }

    Window(
        onCloseRequest = { if (files.confirmReplace(state)) exitApplication() },
        title = windowTitle,
        icon = appIcon,
        state = windowState,
        onKeyEvent = state::handleKeyEvent
    ) {
        CanvasWindowContent(
            state = state,
            theme = theme,
            onThemeSelected = { theme = it },
            files = files
        )
    }
}
