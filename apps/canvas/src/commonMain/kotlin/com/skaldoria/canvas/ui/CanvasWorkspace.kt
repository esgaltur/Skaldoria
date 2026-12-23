package com.skaldoria.canvas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.skaldoria.canvas.io.CanvasDocuments
import com.skaldoria.canvas.io.compileCanvas
import com.skaldoria.canvas.io.defaultCanvasDocuments
import com.skaldoria.canvas.model.CanvasNode
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.canvas.state.CanvasTool
import com.skaldoria.platform.LocalFile
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.LocalDeckBaseDir
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The master spatial whiteboard workspace.
 * Manages pan/zoom interactions, marquee selection, viewport culling, context menus,
 * floating node/edge inspectors, and layer rendering.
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
    var contextMenuTarget by remember { mutableStateOf<CanvasContextMenuTarget?>(null) }

    val workspaceFocusRequester = remember { FocusRequester() }
    val inlineEditorController = remember { CanvasInlineEditorController() }
    var wasTextEditing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!state.isTextEditing) {
            runCatching { workspaceFocusRequester.requestFocus() }
        }
    }
    LaunchedEffect(state.isTextEditing) {
        if (wasTextEditing && !state.isTextEditing) {
            withFrameNanos {}
            runCatching { workspaceFocusRequester.requestFocus() }
        }
        wasTextEditing = state.isTextEditing
    }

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
    val effectiveTool = state.effectiveTool
    val cursorModifier = when {
        presentation != null -> Modifier
        effectiveTool == CanvasTool.Pan -> Modifier.pointerHoverIcon(PointerIcon.Hand, overrideDescendants = true)
        effectiveTool == CanvasTool.Connect -> Modifier.pointerHoverIcon(PointerIcon.Crosshair, overrideDescendants = true)
        else -> Modifier
    }

    fun finishMarquee(additive: Boolean) {
        val mStart = state.marqueeStart
        val mCurrent = state.marqueeCurrent
        if (mStart != null && mCurrent != null && (mStart - mCurrent).distance() > 8f) {
            val screenRect = com.skaldoria.canvas.model.CanvasRect(
                minOf(mStart.x, mCurrent.x),
                minOf(mStart.y, mCurrent.y),
                maxOf(mStart.x, mCurrent.x),
                maxOf(mStart.y, mCurrent.y)
            )
            state.applyMarqueeSelection(screenRect, additive = additive)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(workspaceFocusRequester)
            .focusable()
            .then(cursorModifier)
            .testTag(CanvasTestTags.Workspace)
            .background(theme.background)
            .onSizeChanged {
                canvasSize = Size(it.width.toFloat(), it.height.toFloat())
                state.viewportSize = canvasSize
            }
            .pointerInput(effectiveTool, presentation) {
                if (presentation != null) return@pointerInput
                detectCanvasGestures(
                    onMiddleDrag = { delta ->
                        state.panBy(delta.toCanvasPoint())
                    },
                    onDoubleTap = { tapPos ->
                        contextMenuTarget = null
                        val canvasPos = state.viewport.screenToCanvas(tapPos.toCanvasPoint())
                        state.addNode(canvasPos, startEditing = true)
                    },
                    onTap = { tapPos ->
                        contextMenuTarget = null
                        val clickedEdge = state.findEdgeAt(tapPos.toCanvasPoint())
                        if (clickedEdge != null) {
                            state.selectEdge(clickedEdge.id)
                        } else {
                            state.clearSelection()
                        }
                        runCatching { workspaceFocusRequester.requestFocus() }
                    },
                    onSecondaryClick = { clickPos ->
                        runCatching { workspaceFocusRequester.requestFocus() }
                        val screenPos = clickPos.toCanvasPoint()
                        val clickedEdge = state.findEdgeAt(screenPos)
                        contextMenuTarget = if (clickedEdge != null) {
                            state.selectEdge(clickedEdge.id)
                            CanvasContextMenuTarget.Edge(screenPos, clickedEdge.id)
                        } else {
                            CanvasContextMenuTarget.EmptyCanvas(
                                screenPosition = screenPos,
                                canvasPosition = state.viewport.screenToCanvas(screenPos)
                            )
                        }
                    },
                    onDragStart = { startPos ->
                        contextMenuTarget = null
                        runCatching { workspaceFocusRequester.requestFocus() }
                        when (state.effectiveTool) {
                            CanvasTool.Select -> {
                                state.beginMarquee(startPos.toCanvasPoint())
                            }
                            CanvasTool.Pan -> {
                                // Pan mode
                            }
                            CanvasTool.Connect -> {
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
                        when (state.effectiveTool) {
                            CanvasTool.Pan -> {
                                state.panBy(dragAmount.toCanvasPoint())
                            }
                            CanvasTool.Select -> {
                                state.updateMarquee(change.position.toCanvasPoint(), dragAmount.toCanvasPoint())
                            }
                            CanvasTool.Connect -> {
                                if (state.connectingSourceNodeId != null) {
                                    state.moveConnectionPointerBy(dragAmount.toCanvasPoint())
                                } else {
                                    state.panBy(dragAmount.toCanvasPoint())
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        if (state.effectiveTool == CanvasTool.Select) {
                            finishMarquee(additive = false)
                        } else if (state.effectiveTool == CanvasTool.Connect) {
                            state.finishConnection()
                        }
                        state.cancelMarquee()
                        state.cancelConnection()
                    },
                    onShiftDragEnd = {
                        if (state.effectiveTool == CanvasTool.Select) {
                            finishMarquee(additive = true)
                        } else if (state.effectiveTool == CanvasTool.Connect) {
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
        // The board surface: grid, edges and cards, with wheel and touch navigation attached
        // here rather than on the outer box — the floating chrome below is composed after
        // (on top), so a tap on a toolbar button is never claimed as a pan, and the wheel
        // over the Markdown drawer scrolls its text instead of moving the board.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { event ->
                    if (state.presentation != null) return@onPointerEvent
                    val change = event.changes.firstOrNull() ?: return@onPointerEvent
                    // Raw wheel units differ per platform (desktop: notches; web: browser
                    // pixels or lines). Normalize before the notch-tuned pan/zoom math.
                    val rawDelta = event.changes.fold(Offset.Zero) { acc, c -> acc + c.scrollDelta }
                    val scrollDelta = normalizeWheelDelta(rawDelta)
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
                .pointerInput(presentation) {
                    if (presentation != null) return@pointerInput
                    detectCanvasTouchGestures(
                        hitsNode = { pos ->
                            state.findNodeAt(state.viewport.screenToCanvas(pos.toCanvasPoint())) != null
                        },
                        onPan = { delta -> state.panBy(delta.toCanvasPoint()) },
                        onZoom = { factor, focal -> state.zoomAt(factor, focal.toCanvasPoint()) },
                        onTap = { tapPos ->
                            contextMenuTarget = null
                            val clickedEdge = state.findEdgeAt(tapPos.toCanvasPoint())
                            if (clickedEdge != null) {
                                state.selectEdge(clickedEdge.id)
                            } else {
                                state.clearSelection()
                            }
                            runCatching { workspaceFocusRequester.requestFocus() }
                        },
                        onDoubleTap = { tapPos ->
                            contextMenuTarget = null
                            val canvasPos = state.viewport.screenToCanvas(tapPos.toCanvasPoint())
                            state.addNode(canvasPos, startEditing = true)
                        }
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

            // Relative image paths in a card resolve against the folder of the open `.canvas`.
            val imageBaseDir = remember(state.currentFilePath) {
                state.currentFilePath?.let { LocalFile(it).getParentFile() }
            }
            CompositionLocalProvider(LocalDeckBaseDir provides imageBaseDir) {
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
                                alpha = if (receded) 0.35f else 1f,
                                onSecondaryClick = { screenPos ->
                                    contextMenuTarget = CanvasContextMenuTarget.Node(screenPos, node.id)
                                },
                                onInteract = {
                                    contextMenuTarget = null
                                    if (state.sourceDrawerNodeId == null) {
                                        runCatching { workspaceFocusRequester.requestFocus() }
                                    }
                                    if (state.editingNodeId != null && state.editingNodeId != node.id) {
                                        state.editingNodeId = null
                                    }
                                },
                                onFinishEditing = {
                                    runCatching { workspaceFocusRequester.requestFocus() }
                                    state.editingNodeId = null
                                },
                                inlineEditorController = inlineEditorController
                            )
                        }
                    }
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

        // Layer 5: Floating Selection Inspector HUD (Edge or Node(s))
        val selectedEdge = state.edges.find { it.id == state.selectedEdgeId }
        val selectedNodes = remember(state.nodes, state.selectedNodeIds) {
            if (state.selectedNodeIds.isEmpty()) emptyList()
            else state.nodes.filter { it.id in state.selectedNodeIds }
        }
        if (selectedEdge != null) {
            CanvasEdgeInspector(
                edge = selectedEdge,
                state = state,
                theme = theme,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            )
        } else if (selectedNodes.isNotEmpty()) {
            CanvasNodeInspector(
                selectedNodes = selectedNodes,
                state = state,
                theme = theme,
                inlineEditorController = inlineEditorController,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            )
        }

        // Layer 5.2: Optional Markdown Source Drawer (for code, math, Mermaid, tables)
        val drawerNode = state.sourceDrawerNodeId?.let { drawerId ->
            state.nodes.find { it.id == drawerId }
        }
        if (drawerNode != null) {
            CanvasMarkdownDrawer(
                node = drawerNode,
                state = state,
                theme = theme,
                onClose = {
                    runCatching { workspaceFocusRequester.requestFocus() }
                    state.closeSourceDrawer()
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 74.dp, end = 16.dp, bottom = 24.dp)
            )
        }

        // Layer 5.5: Right-Click Context Menu
        CanvasContextMenu(
            target = contextMenuTarget,
            state = state,
            theme = theme,
            screenWidth = canvasSize.width,
            screenHeight = canvasSize.height,
            onDismiss = { contextMenuTarget = null }
        )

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

        // Layer 7: Bottom-Right Minimap Radar (yields space cleanly when the Markdown Source Drawer is open)
        if (showMinimap && drawerNode == null) {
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
