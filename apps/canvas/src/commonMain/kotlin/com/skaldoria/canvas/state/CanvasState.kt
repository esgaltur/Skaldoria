package com.skaldoria.canvas.state

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import com.skaldoria.canvas.model.*
import kotlin.uuid.Uuid
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Interactive canvas interaction modes.
 */
enum class CanvasTool {
    Select, Connect, Pan
}

/**
 * Pixels of pan per wheel notch, after [com.skaldoria.canvas.ui.normalizeWheelDelta] has made
 * a notch mean the same thing on every platform. 100 matches the browser's own scroll step,
 * so the web board moves exactly as far as the page around it would.
 */
internal const val WHEEL_PAN_SPEED = 100f

/**
 * State management and interactive mutations for Skaldoria Canvas.
 */
class CanvasState(initialDocument: CanvasDocument? = null) {

    var document by mutableStateOf(initialDocument ?: defaultDocument())
        private set

    var currentFilePath by mutableStateOf<String?>(null)
        private set
    var isDirty by mutableStateOf(false)
        private set

    var activeTool by mutableStateOf(CanvasTool.Select)
        private set

    /** True while the user holds Spacebar for temporary hand panning. */
    var isSpacePanning by mutableStateOf(false)
        private set

    /** Active interaction tool, accounting for temporary Space-hold panning. */
    val effectiveTool: CanvasTool
        get() = if (isSpacePanning) CanvasTool.Pan else activeTool

    var selectedNodeIds by mutableStateOf(setOf<String>())
    var selectedEdgeId by mutableStateOf<String?>(null)
    var editingNodeId by mutableStateOf<String?>(null)
    /** Node currently open in the optional Markdown Source Drawer, or null when closed. */
    var sourceDrawerNodeId by mutableStateOf<String?>(null)
        private set

    /** True whenever a text field (inline node editor or Markdown source drawer) owns keyboard input. */
    val isTextEditing: Boolean
        get() = editingNodeId != null || sourceDrawerNodeId != null

    // Interactive connection in progress
    var connectingSourceNodeId by mutableStateOf<String?>(null)
    var connectingSourcePort by mutableStateOf(EdgePort.Auto)
    var connectingTargetPosition by mutableStateOf<CanvasPoint?>(null)

    // Interactive marquee selection in progress
    var marqueeStart by mutableStateOf<CanvasPoint?>(null)
        private set
    var marqueeCurrent by mutableStateOf<CanvasPoint?>(null)
        private set

    // History for Undo / Redo
    private val undoStack = mutableStateListOf<CanvasDocument>()
    private val redoStack = mutableStateListOf<CanvasDocument>()
    private var nodeTransformStart: CanvasDocument? = null

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    val nodes: List<CanvasNode> get() = document.nodes
    val edges: List<CanvasEdge> get() = document.edges
    /** The running presentation, or null while editing. See [startPresentation]. */
    var presentation by mutableStateOf<CanvasPresentation?>(null)
        private set

    /**
     * What the screen shows: the presentation camera while presenting, else the saved view.
     * Operations that *change* the saved view read [savedViewport] instead, so a camera position
     * can never leak into the document.
     */
    val viewport: CanvasViewport get() = presentation?.camera ?: document.viewport

    private val savedViewport: CanvasViewport get() = document.viewport

    /** Opens the side Markdown Source Drawer for [nodeId], exiting inline editing if active. */
    fun openSourceDrawer(nodeId: String) {
        if (nodes.none { it.id == nodeId }) return
        selectedNodeIds = setOf(nodeId)
        selectedEdgeId = null
        editingNodeId = null
        isSpacePanning = false
        sourceDrawerNodeId = nodeId
    }

    /** Closes the Markdown Source Drawer while keeping the node selected. */
    fun closeSourceDrawer() {
        sourceDrawerNodeId = null
    }

    /**
     * Starts a tour: the whole board, then every card in [CanvasReadingOrder] — the order the deck
     * export uses. Does nothing on an empty board. Clears selection and any edit in progress, since
     * neither belongs on an audience's screen.
     */
    fun startPresentation() {
        if (nodes.isEmpty()) return
        isSpacePanning = false
        cancelConnection()
        cancelMarquee()
        clearSelection()
        editingNodeId = null
        sourceDrawerNodeId = null
        val stops = listOf(PresentationStop.Overview) +
            CanvasReadingOrder.of(document).map { PresentationStop.Card(it.id) }
        presentation = CanvasPresentation(stops, startCamera = document.viewport)
    }

    /** Ends the tour and returns to the saved view, exactly as it was. */
    fun stopPresentation() {
        presentation = null
    }

    fun selectTool(tool: CanvasTool) {
        if (activeTool == tool && !isSpacePanning) return
        isSpacePanning = false
        cancelConnection()
        cancelMarquee()
        activeTool = tool
    }

    /** Toggles temporary Space-hold panning without mutating [activeTool]. */
    fun updateSpacePanning(active: Boolean) {
        if (active) {
            if (presentation != null || isTextEditing || isSpacePanning) return
            cancelConnection()
            cancelMarquee()
            isSpacePanning = true
        } else {
            isSpacePanning = false
        }
    }

    fun beginMarquee(screenPosition: CanvasPoint) {
        marqueeStart = screenPosition
        marqueeCurrent = screenPosition
    }

    fun updateMarquee(screenPosition: CanvasPoint, delta: CanvasPoint) {
        val current = marqueeCurrent ?: marqueeStart ?: screenPosition
        marqueeCurrent = current + delta
    }

    fun cancelMarquee() {
        marqueeStart = null
        marqueeCurrent = null
    }

    private fun pushHistory() {
        recordHistory(document)
        isDirty = true
    }

    private fun recordHistory(snapshot: CanvasDocument) {
        undoStack.add(snapshot)
        if (undoStack.size > 50) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(document)
            restore(undoStack.removeAt(undoStack.lastIndex))
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(document)
            restore(redoStack.removeAt(redoStack.lastIndex))
        }
    }

    /**
     * Applies a history snapshot to the *content* only.
     *
     * The viewport lives in the document but is navigation, not an edit — panning records no
     * history. Restoring it threw the view back to wherever it was when the undone edit was made.
     * Selection is pruned for the same reason: undoing an add left the removed card selected, so
     * the next Delete recorded a no-op history entry and marked the document dirty.
     */
    private fun restore(snapshot: CanvasDocument) {
        document = snapshot.copy(viewport = document.viewport)
        val nodeIds = snapshot.nodes.mapTo(HashSet()) { it.id }
        selectedNodeIds = selectedNodeIds.filterTo(HashSet()) { it in nodeIds }
        if (snapshot.edges.none { it.id == selectedEdgeId }) selectedEdgeId = null
        if (editingNodeId !in nodeIds) editingNodeId = null
        if (sourceDrawerNodeId !in nodeIds) sourceDrawerNodeId = null
        isDirty = true
    }

    // --- Viewport Operations ---

    /**
     * Last known workspace size in screen pixels, kept by the workspace so keyboard zoom can
     * aim at the centre of the view without the state owning a layout.
     */
    var viewportSize by mutableStateOf(Size(1280f, 800f))

    /** Zooms about the centre of the view — what Ctrl+= / Ctrl+- do. */
    fun zoomAtViewportCenter(factor: Float) {
        zoomAt(factor, CanvasPoint(viewportSize.width / 2f, viewportSize.height / 2f))
    }

    fun panBy(delta: CanvasPoint) {
        if (delta == CanvasPoint.Zero) return
        val newVp = savedViewport.copy(
            panX = savedViewport.panX + delta.x,
            panY = savedViewport.panY + delta.y
        )
        document = document.copy(viewport = newVp)
        isDirty = true
    }

    fun zoomAt(factor: Float, focalPoint: CanvasPoint) {
        val oldZoom = savedViewport.zoom
        val newZoom = (oldZoom * factor).coerceIn(CanvasViewport.MIN_ZOOM, CanvasViewport.MAX_ZOOM)
        if (newZoom == oldZoom) return

        // Keep focal point stationary in screen coordinates
        val canvasFocalX = (focalPoint.x - savedViewport.panX) / oldZoom
        val canvasFocalY = (focalPoint.y - savedViewport.panY) / oldZoom

        val newPanX = focalPoint.x - canvasFocalX * newZoom
        val newPanY = focalPoint.y - canvasFocalY * newZoom

        document = document.copy(
            viewport = CanvasViewport(panX = newPanX, panY = newPanY, zoom = newZoom)
        )
        isDirty = true
    }

    fun zoomFromWheel(scrollDeltaY: Float, focalPoint: CanvasPoint) {
        if (scrollDeltaY == 0f) return
        val factor = exp(-scrollDeltaY * 0.12f).coerceIn(0.8f, 1.25f)
        zoomAt(factor, focalPoint)
    }

    fun panFromWheel(scrollDelta: CanvasPoint, horizontal: Boolean) {
        val primaryDelta = if (scrollDelta.y != 0f) scrollDelta.y else scrollDelta.x
        val pan = if (horizontal) {
            CanvasPoint(-primaryDelta * WHEEL_PAN_SPEED, 0f)
        } else {
            CanvasPoint(-scrollDelta.x * WHEEL_PAN_SPEED, -scrollDelta.y * WHEEL_PAN_SPEED)
        }
        panBy(pan)
    }

    fun resetViewport() {
        if (savedViewport == CanvasViewport()) return
        document = document.copy(viewport = CanvasViewport(panX = 0f, panY = 0f, zoom = 1f))
        isDirty = true
    }

    fun zoomToFit(screenWidth: Float, screenHeight: Float) {
        if (nodes.isEmpty()) {
            resetViewport()
            return
        }

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        nodes.forEach {
            minX = min(minX, it.x)
            minY = min(minY, it.y)
            maxX = max(maxX, it.x + it.width)
            maxY = max(maxY, it.y + it.height)
        }

        val padding = 80f
        val contentW = (maxX - minX) + padding * 2
        val contentH = (maxY - minY) + padding * 2

        val scaleX = screenWidth / contentW
        val scaleY = screenHeight / contentH
        val newZoom = min(scaleX, scaleY).coerceIn(0.2f, 1.5f)

        val centerX = (minX + maxX) / 2f
        val centerY = (minY + maxY) / 2f

        val newPanX = screenWidth / 2f - centerX * newZoom
        val newPanY = screenHeight / 2f - centerY * newZoom

        document = document.copy(
            viewport = CanvasViewport(panX = newPanX, panY = newPanY, zoom = newZoom)
        )
        isDirty = true
    }

    // --- Node Operations ---

    fun addNode(
        canvasPos: CanvasPoint,
        markdown: String = "",
        color: NodeColor = NodeColor.Default,
        width: Float = CanvasNode.DEFAULT_WIDTH,
        height: Float = CanvasNode.DEFAULT_HEIGHT,
        shape: NodeShape = NodeShape.Card,
        startEditing: Boolean = false
    ): CanvasNode {
        pushHistory()
        val nextZ = (nodes.maxOfOrNull { it.zIndex } ?: 0) + 1
        val newNode = CanvasNode(
            id = Uuid.random().toString(),
            x = canvasPos.x,
            y = canvasPos.y,
            width = width,
            height = height,
            markdown = markdown,
            color = color,
            zIndex = nextZ,
            shape = shape
        )
        document = document.copy(nodes = document.nodes + newNode)
        selectedNodeIds = setOf(newNode.id)
        selectedEdgeId = null
        sourceDrawerNodeId = null
        editingNodeId = if (startEditing) newNode.id else null
        return newNode
    }

    fun updateNodeMarkdown(nodeId: String, newMarkdown: String) {
        val node = nodes.find { it.id == nodeId } ?: return
        if (node.markdown == newMarkdown) return
        pushHistory()
        document = document.copy(
            nodes = nodes.map { if (it.id == nodeId) it.copy(markdown = newMarkdown) else it }
        )
    }

    fun updateNodeColor(nodeId: String, newColor: NodeColor) {
        val node = nodes.find { it.id == nodeId } ?: return
        if (node.color == newColor) return
        pushHistory()
        document = document.copy(
            nodes = nodes.map { if (it.id == nodeId) it.copy(color = newColor) else it }
        )
    }

    fun updateSelectedNodesColor(newColor: NodeColor) {
        val targets = nodes.filter { it.id in selectedNodeIds }
        if (targets.isEmpty() || targets.all { it.color == newColor }) return
        pushHistory()
        document = document.copy(
            nodes = nodes.map { if (it.id in selectedNodeIds) it.copy(color = newColor) else it }
        )
    }

    fun updateSelectedNodesShape(newShape: NodeShape) {
        val targets = nodes.filter { it.id in selectedNodeIds }
        if (targets.isEmpty() || targets.all { it.shape == newShape }) return
        pushHistory()
        document = document.copy(
            nodes = nodes.map { if (it.id in selectedNodeIds) it.copy(shape = newShape) else it }
        )
    }

    fun bringSelectedToFront() {
        val selected = nodes.filter { it.id in selectedNodeIds }.sortedBy { it.zIndex }
        if (selected.isEmpty() || selected.size == nodes.size) return
        val maxOtherZ = nodes.filterNot { it.id in selectedNodeIds }.maxOfOrNull { it.zIndex } ?: return
        if (selected.first().zIndex > maxOtherZ) return
        pushHistory()
        val newZById = selected.mapIndexed { index, node -> node.id to (maxOtherZ + 1 + index) }.toMap()
        document = document.copy(
            nodes = nodes.map { node -> newZById[node.id]?.let { node.copy(zIndex = it) } ?: node }
        )
    }

    fun sendSelectedToBack() {
        val selected = nodes.filter { it.id in selectedNodeIds }.sortedBy { it.zIndex }
        if (selected.isEmpty() || selected.size == nodes.size) return
        val minOtherZ = nodes.filterNot { it.id in selectedNodeIds }.minOfOrNull { it.zIndex } ?: return
        if (selected.last().zIndex < minOtherZ) return
        pushHistory()
        val startZ = minOtherZ - selected.size
        val newZById = selected.mapIndexed { index, node -> node.id to (startZ + index) }.toMap()
        document = document.copy(
            nodes = nodes.map { node -> newZById[node.id]?.let { node.copy(zIndex = it) } ?: node }
        )
    }

    /**
     * Duplicates all selected nodes (and any edges whose endpoints are both selected),
     * offsetting them by [offset] and selecting the new copies in a single undoable step.
     */
    fun duplicateSelected(offset: CanvasPoint = CanvasPoint(40f, 40f)): List<CanvasNode> {
        val selected = nodes.filter { it.id in selectedNodeIds }.sortedBy { it.zIndex }
        if (selected.isEmpty()) return emptyList()
        pushHistory()

        var nextZ = (nodes.maxOfOrNull { it.zIndex } ?: 0) + 1
        val idRemap = HashMap<String, String>(selected.size)
        val copies = selected.map { original ->
            val copyId = Uuid.random().toString()
            idRemap[original.id] = copyId
            original.copy(
                id = copyId,
                x = original.x + offset.x,
                y = original.y + offset.y,
                zIndex = nextZ++
            )
        }
        val copiedEdges = edges.mapNotNull { edge ->
            val newFrom = idRemap[edge.fromNodeId]
            val newTo = idRemap[edge.toNodeId]
            if (newFrom != null && newTo != null) {
                edge.copy(id = Uuid.random().toString(), fromNodeId = newFrom, toNodeId = newTo)
            } else null
        }

        document = document.copy(
            nodes = document.nodes + copies,
            edges = document.edges + copiedEdges
        )
        selectedNodeIds = copies.map { it.id }.toSet()
        selectedEdgeId = null
        editingNodeId = null
        sourceDrawerNodeId = null
        return copies
    }

    /** Moves selected nodes by [deltaCanvas] as a discrete, undoable action (e.g. arrow-key nudge). */
    fun nudgeSelectedNodes(deltaCanvas: CanvasPoint) {
        if (selectedNodeIds.isEmpty() || (deltaCanvas.x == 0f && deltaCanvas.y == 0f)) return
        pushHistory()
        document = document.copy(
            nodes = nodes.map { node ->
                if (node.id in selectedNodeIds) {
                    node.copy(x = node.x + deltaCanvas.x, y = node.y + deltaCanvas.y)
                } else node
            }
        )
    }

    fun moveSelectedNodes(deltaCanvas: CanvasPoint) {
        if (selectedNodeIds.isEmpty() || (deltaCanvas.x == 0f && deltaCanvas.y == 0f)) return
        document = document.copy(
            nodes = nodes.map { node ->
                if (selectedNodeIds.contains(node.id)) {
                    node.copy(x = node.x + deltaCanvas.x, y = node.y + deltaCanvas.y)
                } else node
            }
        )
        isDirty = true
    }

    fun beginNodeTransform() {
        if (nodeTransformStart == null) nodeTransformStart = document
    }

    fun endNodeTransform() {
        val start = nodeTransformStart ?: return
        nodeTransformStart = null
        if (start != document) {
            recordHistory(start)
            isDirty = true
        }
    }

    fun resizeNode(nodeId: String, deltaWidth: Float, deltaHeight: Float) {
        val node = nodes.find { it.id == nodeId } ?: return
        val newW = max(CanvasNode.MIN_WIDTH, node.width + deltaWidth)
        val newH = max(CanvasNode.MIN_HEIGHT, node.height + deltaHeight)
        document = document.copy(
            nodes = nodes.map { if (it.id == nodeId) it.copy(width = newW, height = newH) else it }
        )
        isDirty = true
    }

    fun deleteSelected() {
        if (selectedNodeIds.isEmpty() && selectedEdgeId == null) return
        pushHistory()

        val remainingNodes = nodes.filterNot { selectedNodeIds.contains(it.id) }
        val remainingEdges = edges.filterNot { edge ->
            edge.id == selectedEdgeId ||
            selectedNodeIds.contains(edge.fromNodeId) ||
            selectedNodeIds.contains(edge.toNodeId)
        }

        document = document.copy(nodes = remainingNodes, edges = remainingEdges)
        selectedNodeIds = emptySet()
        selectedEdgeId = null
        editingNodeId = null
        sourceDrawerNodeId = null
    }

    // --- Edge Operations ---

    fun addEdge(
        fromId: String,
        toId: String,
        fromPort: EdgePort = EdgePort.Auto,
        toPort: EdgePort = EdgePort.Auto,
        label: String = "",
        style: EdgeStyle = EdgeStyle.Solid
    ): CanvasEdge? {
        if (fromId == toId || nodes.none { it.id == fromId } || nodes.none { it.id == toId }) return null
        // Avoid duplicate identical edge
        val exists = edges.any { it.fromNodeId == fromId && it.toNodeId == toId }
        if (exists) return null

        pushHistory()
        val newEdge = CanvasEdge(
            id = Uuid.random().toString(),
            fromNodeId = fromId,
            toNodeId = toId,
            fromPort = fromPort,
            toPort = toPort,
            label = label,
            style = style
        )
        document = document.copy(edges = document.edges + newEdge)
        selectedEdgeId = newEdge.id
        return newEdge
    }

    fun beginConnection(sourceNodeId: String, sourcePort: EdgePort, pointerScreenPosition: CanvasPoint) {
        if (nodes.none { it.id == sourceNodeId }) return
        connectingSourceNodeId = sourceNodeId
        connectingSourcePort = sourcePort
        connectingTargetPosition = pointerScreenPosition
    }

    fun moveConnectionPointerBy(screenDelta: CanvasPoint) {
        connectingTargetPosition = connectingTargetPosition?.plus(screenDelta)
    }

    fun finishConnection(): CanvasEdge? {
        val sourceId = connectingSourceNodeId
        val targetPosition = connectingTargetPosition
        val sourcePort = connectingSourcePort
        cancelConnection()
        if (sourceId == null || targetPosition == null) return null

        val targetCanvasPosition = viewport.screenToCanvas(targetPosition)
        val targetNode = findNodeAt(targetCanvasPosition) ?: return null
        if (targetNode.id == sourceId) return null
        return addEdge(
            fromId = sourceId,
            toId = targetNode.id,
            fromPort = sourcePort,
            toPort = EdgePort.Auto
        )
    }

    fun cancelConnection() {
        connectingSourceNodeId = null
        connectingSourcePort = EdgePort.Auto
        connectingTargetPosition = null
    }

    fun updateEdgeLabel(edgeId: String, newLabel: String) {
        val edge = edges.find { it.id == edgeId } ?: return
        if (edge.label == newLabel) return
        pushHistory()
        document = document.copy(
            edges = edges.map { if (it.id == edgeId) it.copy(label = newLabel) else it }
        )
    }

    fun updateEdgeStyle(edgeId: String, newStyle: EdgeStyle) {
        val edge = edges.find { it.id == edgeId } ?: return
        if (edge.style == newStyle) return
        pushHistory()
        document = document.copy(
            edges = edges.map { if (it.id == edgeId) it.copy(style = newStyle) else it }
        )
    }

    fun updateEdgeColor(edgeId: String, newColor: NodeColor?) {
        val edge = edges.find { it.id == edgeId } ?: return
        if (edge.color == newColor) return
        pushHistory()
        document = document.copy(
            edges = edges.map { if (it.id == edgeId) it.copy(color = newColor) else it }
        )
    }

    fun deleteEdge(edgeId: String) {
        if (edges.none { it.id == edgeId }) return
        pushHistory()
        document = document.copy(edges = edges.filterNot { it.id == edgeId })
        if (selectedEdgeId == edgeId) selectedEdgeId = null
    }

    // --- Hit-Testing Operations ---

    fun findEdgeAt(screenPoint: CanvasPoint, threshold: Float = 14f): CanvasEdge? {
        val nodeMap = nodes.associateBy { it.id }
        for (edge in edges.reversed()) {
            val fromNode = nodeMap[edge.fromNodeId] ?: continue
            val toNode = nodeMap[edge.toNodeId] ?: continue
            val (startCanvas, endCanvas) = CanvasGeometry.resolvePorts(
                fromNode, toNode, edge.fromPort, edge.toPort
            )
            val startScreen = viewport.canvasToScreen(startCanvas)
            val endScreen = viewport.canvasToScreen(endCanvas)
            if (CanvasGeometry.isPointNearBezier(screenPoint, startScreen, endScreen, threshold)) {
                return edge
            }
        }
        return null
    }

    fun findNodeAt(canvasPoint: CanvasPoint): CanvasNode? {
        return nodes.filter { it.bounds.contains(canvasPoint) }
            .maxByOrNull { it.zIndex }
    }

    // --- Selection Operations ---

    fun selectNode(nodeId: String, multiSelect: Boolean = false) {
        if (multiSelect) {
            selectedNodeIds = if (selectedNodeIds.contains(nodeId)) {
                selectedNodeIds - nodeId
            } else {
                selectedNodeIds + nodeId
            }
            if (selectedNodeIds.size != 1) sourceDrawerNodeId = null
        } else {
            selectedNodeIds = setOf(nodeId)
            if (sourceDrawerNodeId != null) sourceDrawerNodeId = nodeId
        }
        selectedEdgeId = null
    }

    fun selectEdge(edgeId: String) {
        selectedEdgeId = edgeId
        selectedNodeIds = emptySet()
        editingNodeId = null
        sourceDrawerNodeId = null
    }

    fun selectAll() {
        selectedNodeIds = nodes.map { it.id }.toSet()
        selectedEdgeId = null
        sourceDrawerNodeId = null
    }

    fun clearSelection() {
        selectedNodeIds = emptySet()
        selectedEdgeId = null
        editingNodeId = null
        sourceDrawerNodeId = null
    }

    fun applyMarqueeSelection(screenRect: CanvasRect, additive: Boolean = false) {
        val canvasTopLeft = viewport.screenToCanvas(screenRect.topLeft)
        val canvasBottomRight = viewport.screenToCanvas(screenRect.bottomRight)
        val canvasRect = CanvasRect(
            minOf(canvasTopLeft.x, canvasBottomRight.x),
            minOf(canvasTopLeft.y, canvasBottomRight.y),
            maxOf(canvasTopLeft.x, canvasBottomRight.x),
            maxOf(canvasTopLeft.y, canvasBottomRight.y)
        )
        val intersectingIds = nodes.filter { it.bounds.overlaps(canvasRect) }.map { it.id }.toSet()
        selectedNodeIds = if (additive) selectedNodeIds + intersectingIds else intersectingIds
        selectedEdgeId = null
    }

    // --- Viewport Culling ---

    fun getVisibleNodes(screenWidth: Float, screenHeight: Float): List<CanvasNode> {
        val viewportRect = viewport.visibleCanvasRect(screenWidth, screenHeight)
        return nodes.filter { CanvasGeometry.isNodeVisible(it, viewportRect) }
            .sortedBy { it.zIndex }
    }

    /** Edges whose complete Bézier control bounds intersect the padded visible viewport. */
    fun getVisibleEdges(screenWidth: Float, screenHeight: Float, margin: Float = 100f): List<CanvasEdge> {
        val visible = viewport.visibleCanvasRect(screenWidth, screenHeight)
        val padded = CanvasRect(
            visible.left - margin,
            visible.top - margin,
            visible.right + margin,
            visible.bottom + margin
        )
        val nodeMap = nodes.associateBy { it.id }
        return edges.filter { edge ->
            val from = nodeMap[edge.fromNodeId] ?: return@filter false
            val to = nodeMap[edge.toNodeId] ?: return@filter false
            val (start, end) = CanvasGeometry.resolvePorts(from, to, edge.fromPort, edge.toPort)
            val curve = CanvasGeometry.bezierBetween(start, end)
            val curveBounds = CanvasRect(
                left = minOf(curve.start.x, curve.control1.x, curve.control2.x, curve.end.x),
                top = minOf(curve.start.y, curve.control1.y, curve.control2.y, curve.end.y),
                right = maxOf(curve.start.x, curve.control1.x, curve.control2.x, curve.end.x),
                bottom = maxOf(curve.start.y, curve.control1.y, curve.control2.y, curve.end.y)
            )
            curveBounds.overlaps(padded)
        }
    }

    // --- File & Document Management ---

    fun loadDocument(doc: CanvasDocument, filePath: String? = null) {
        document = doc
        currentFilePath = filePath
        isDirty = false
        isSpacePanning = false
        selectedNodeIds = emptySet()
        selectedEdgeId = null
        editingNodeId = null
        sourceDrawerNodeId = null
        nodeTransformStart = null
        undoStack.clear()
        redoStack.clear()
    }

    /** Called only after durable storage has completed successfully. */
    fun markSaved(filePath: String) {
        currentFilePath = filePath
        isDirty = false
    }

    companion object {
        fun defaultDocument(): CanvasDocument {
            val node1 = CanvasNode(
                id = "n1",
                x = 100f,
                y = 100f,
                width = 340f,
                height = 220f,
                markdown = "# Welcome to Canvas\n\n*Spatial 2D Whiteboard & Deck Compiler*\n\n- Connect ideas with **directional arrows**\n- Write full Markdown, code & math\n- Export straight to presentations!",
                color = NodeColor.Indigo,
                zIndex = 1
            )
            val node2 = CanvasNode(
                id = "n2",
                x = 540f,
                y = 100f,
                width = 340f,
                height = 240f,
                markdown = "## Architecture Flow\n\n```mermaid\ngraph LR\n  Canvas[Canvas Graph]-->|Compile|Deck[Skaldoria Deck]\n  Deck-->|Render|Slides[60 FPS Slides]\n```\n\nSeamless ecosystem integration.",
                color = NodeColor.Cyan,
                zIndex = 2
            )
            val node3 = CanvasNode(
                id = "n3",
                x = 320f,
                y = 420f,
                width = 340f,
                height = 200f,
                markdown = "### Formula & Logic\n\nInline math and block formulas:\n$$\\mathcal{L}_{canvas} = \\sum_{i} \\| v_i - p_i \\|^2$$\n\nDouble click any card to edit!",
                color = NodeColor.Emerald,
                zIndex = 3
            )

            val edge1 = CanvasEdge(
                id = "e1",
                fromNodeId = "n1",
                toNodeId = "n2",
                label = "Flow",
                style = EdgeStyle.Solid
            )
            val edge2 = CanvasEdge(
                id = "e2",
                fromNodeId = "n2",
                toNodeId = "n3",
                label = "Specifies",
                style = EdgeStyle.Dashed
            )

            return CanvasDocument(
                title = "Skaldoria Spatial Map",
                nodes = listOf(node1, node2, node3),
                edges = listOf(edge1, edge2),
                viewport = CanvasViewport(panX = 50f, panY = 50f, zoom = 0.95f)
            )
        }
    }
}
