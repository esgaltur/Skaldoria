package com.skaldoria.canvas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.skaldoria.canvas.io.compileCanvas
import com.skaldoria.canvas.io.CanvasDocuments
import com.skaldoria.canvas.io.defaultCanvasDocuments
import com.skaldoria.canvas.model.CanvasNode
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.theme.PresentationTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The master spatial whiteboard workspace.
 * Manages pan/zoom interactions, marquee selection, viewport culling, and layer rendering.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CanvasWorkspace(
    state: CanvasState,
    theme: PresentationTheme,
    onThemeSelected: (PresentationTheme) -> Unit,
    files: CanvasDocuments = defaultCanvasDocuments(),
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(Size(1280f, 800f)) }
    var showMinimap by remember { mutableStateOf(true) }

    // Export dialog states
    var exportDeckContent by remember { mutableStateOf<String?>(null) }
    var exportDocContent by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val exportScope = rememberCoroutineScope()
    fun compile(presentation: Boolean) {
        if (exporting) return
        val snapshot = state.document
        exporting = true
        exportScope.launch {
            try {
                val result = compileCanvas(snapshot, presentation)
                if (presentation) exportDeckContent = result else exportDocContent = result
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { exportError = failure.message ?: "Could not compile canvas" }
            finally { exporting = false }
        }
    }

    // While presenting, the board is a stage: no editing chrome, no editing gestures.
    val presentation = state.presentation

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(CanvasTestTags.Workspace)
            .background(theme.background)
            .onSizeChanged {
                canvasSize = Size(it.width.toFloat(), it.height.toFloat())
            }
            .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { event ->
                if (state.presentation != null) return@onPointerEvent
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                val scrollDelta = change.scrollDelta
                val isZoom = event.keyboardModifiers.isCtrlPressed ||
                    event.keyboardModifiers.isMetaPressed
                val isShift = event.keyboardModifiers.isShiftPressed

                if (isZoom) {
                    state.zoomFromWheel(scrollDelta.y, change.position.toCanvasPoint())
                } else {
                    state.panFromWheel(scrollDelta.toCanvasPoint(), horizontal = isShift)
                }
                event.changes.forEach { it.consume() }
            }
            .pointerInput(state.activeTool, presentation) {
                if (presentation != null) return@pointerInput
                detectCanvasGestures(
                    onMiddleDrag = { delta ->
                        state.panBy(delta.toCanvasPoint())
                    },
                    onDoubleTap = { tapPos ->
                        val canvasPos = state.viewport.screenToCanvas(tapPos.toCanvasPoint())
                        state.addNode(canvasPos)
                    },
                    onTap = { tapPos ->
                        val clickedEdge = state.findEdgeAt(tapPos.toCanvasPoint())
                        if (clickedEdge != null) {
                            state.selectEdge(clickedEdge.id)
                        } else {
                            state.clearSelection()
                        }
                    },
                    onDragStart = { startPos ->
                        when (state.activeTool) {
                            com.skaldoria.canvas.state.CanvasTool.Select -> {
                                state.beginMarquee(startPos.toCanvasPoint())
                            }
                            com.skaldoria.canvas.state.CanvasTool.Pan -> {
                                // Pan mode
                            }
                            com.skaldoria.canvas.state.CanvasTool.Connect -> {
                                val canvasStart = state.viewport.screenToCanvas(startPos.toCanvasPoint())
                                val node = state.findNodeAt(canvasStart)
                                if (node != null) {
                                    state.beginConnection(
                                        sourceNodeId = node.id,
                                        sourcePort = com.skaldoria.canvas.model.EdgePort.Auto,
                                        pointerScreenPosition = startPos.toCanvasPoint()
                                    )
                                }
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        when (state.activeTool) {
                            com.skaldoria.canvas.state.CanvasTool.Pan -> {
                                state.panBy(dragAmount.toCanvasPoint())
                            }
                            com.skaldoria.canvas.state.CanvasTool.Select -> {
                                state.updateMarquee(change.position.toCanvasPoint(), dragAmount.toCanvasPoint())
                            }
                            com.skaldoria.canvas.state.CanvasTool.Connect -> {
                                if (state.connectingSourceNodeId != null) {
                                    state.moveConnectionPointerBy(dragAmount.toCanvasPoint())
                                } else {
                                    state.panBy(dragAmount.toCanvasPoint())
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        if (state.activeTool == com.skaldoria.canvas.state.CanvasTool.Select) {
                            val mStart = state.marqueeStart
                            val mCurrent = state.marqueeCurrent
                            if (mStart != null && mCurrent != null && (mStart - mCurrent).distance() > 8f) {
                                val screenRect = com.skaldoria.canvas.model.CanvasRect(
                                    minOf(mStart.x, mCurrent.x),
                                    minOf(mStart.y, mCurrent.y),
                                    maxOf(mStart.x, mCurrent.x),
                                    maxOf(mStart.y, mCurrent.y)
                                )
                                state.applyMarqueeSelection(screenRect)
                            }
                        } else if (state.activeTool == com.skaldoria.canvas.state.CanvasTool.Connect) {
                            state.finishConnection()
                        }
                        state.cancelMarquee()
                        state.cancelConnection()
                    },
                    onDragCancel = {
                        state.cancelMarquee()
                        state.cancelConnection()
                    },
                    consumeDown = true
                )
            }
    ) {
        // Layer 1: Infinite Coordinate Background Grid
        if (presentation == null) {
            CanvasBackgroundGrid(
                viewport = state.viewport,
                theme = theme
            )
        }

        // Layer 2: Graph Connections & Edges
        val visibleEdges = remember(state.edges, state.nodes, state.viewport, canvasSize) {
            state.getVisibleEdges(canvasSize.width, canvasSize.height)
        }
        CanvasEdgeRenderer(
            state = state,
            edges = visibleEdges,
            theme = theme
        )

        // Layer 3: Virtualized Spatial Cards (Viewport Culled for 60fps)
        val visibleNodes = remember(state.nodes, state.viewport, canvasSize) {
            state.getVisibleNodes(canvasSize.width, canvasSize.height)
        }

        visibleNodes
            .sortedWith(compareBy<CanvasNode> { it.id in state.selectedNodeIds }.thenBy { it.zIndex })
            .forEach { node ->
                key(node.id) {
                    // The presented card stands out; the rest recede but stay visible as context.
                    val receded = presentation?.currentNodeId?.let { it != node.id } == true
                    CanvasNodeCard(
                        node = node,
                        state = state,
                        theme = theme,
                        alpha = if (receded) 0.35f else 1f
                    )
                }
            }

        if (presentation != null) {
            CanvasPresentationLayer(presentation, state, canvasSize, theme)
            return@Box
        }

        // Layer 4: Marquee Selection Rectangle
        val mStart = state.marqueeStart
        val mCurrent = state.marqueeCurrent
        if (mStart != null && mCurrent != null && (mStart - mCurrent).distance() > 6f) {
            val marqueeRect = Rect(
                minOf(mStart.x, mCurrent.x),
                minOf(mStart.y, mCurrent.y),
                maxOf(mStart.x, mCurrent.x),
                maxOf(mStart.y, mCurrent.y)
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    color = theme.primary.copy(alpha = 0.12f),
                    topLeft = marqueeRect.topLeft,
                    size = marqueeRect.size
                )
                drawRect(
                    color = theme.primary,
                    topLeft = marqueeRect.topLeft,
                    size = marqueeRect.size,
                    style = Stroke(width = 1.5f)
                )
            }
        }

        // Layer 5: Selected Edge Floating Inspector HUD
        val selectedEdge = state.edges.find { it.id == state.selectedEdgeId }
        if (selectedEdge != null) {
            CanvasEdgeInspector(
                edge = selectedEdge,
                state = state,
                theme = theme,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            )
        }

        // Layer 6: Top Floating Glassmorphism Toolbar
        CanvasToolbar(
            state = state,
            currentTheme = theme,
            onThemeSelected = onThemeSelected,
            showMinimap = showMinimap,
            onToggleMinimap = { showMinimap = !showMinimap },
            onExportDeck = {
                compile(presentation = true)
            },
            onExportDocument = {
                compile(presentation = false)
            },
            onNewDocument = {
                files.requestNewDocument(state)
            },
            onSaveDocument = {
                files.requestSave(state)
            },
            onOpenDocument = {
                files.requestOpen(state)
            },
            screenWidth = canvasSize.width,
            screenHeight = canvasSize.height,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp)
        )

        // Layer 7: Bottom-Right Minimap Radar
        if (showMinimap) {
            CanvasMinimap(
                state = state,
                theme = theme,
                screenWidth = canvasSize.width,
                screenHeight = canvasSize.height,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            )
        }

        if (exporting) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        exportError?.let { message ->
            androidx.compose.material3.AlertDialog(onDismissRequest = { exportError = null },
                title = { androidx.compose.material3.Text("Export failed") },
                text = { androidx.compose.material3.Text(message) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { exportError = null }) { androidx.compose.material3.Text("Close") } })
        }
        // Export Deck Dialog
        exportDeckContent?.let { deckMd ->
            ExportDialog(
                title = "Export to Presentation Deck",
                content = deckMd,
                theme = theme,
                isPresentationDeck = true,
                onDismiss = { exportDeckContent = null }
            )
        }

        // Export Document Dialog
        exportDocContent?.let { docMd ->
            ExportDialog(
                title = "Export to Markdown Document",
                content = docMd,
                theme = theme,
                isPresentationDeck = false,
                onDismiss = { exportDocContent = null }
            )
        }
    }
}
