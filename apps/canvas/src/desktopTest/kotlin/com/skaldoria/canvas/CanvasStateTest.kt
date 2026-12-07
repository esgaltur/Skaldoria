package com.skaldoria.canvas

import com.skaldoria.canvas.model.CanvasPoint as Offset
import com.skaldoria.canvas.model.CanvasRect as Rect
import com.skaldoria.canvas.model.*
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.canvas.state.CanvasTool
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CanvasStateTest {

    @Test
    fun testAddNodeAndSelection() {
        val state = CanvasState(CanvasDocument())
        assertEquals(0, state.nodes.size)

        val node = state.addNode(Offset(100f, 150f), "## Test Node", NodeColor.Emerald)
        assertEquals(1, state.nodes.size)
        assertEquals(100f, node.x)
        assertEquals(150f, node.y)
        assertEquals(NodeColor.Emerald, node.color)
        assertTrue(state.selectedNodeIds.contains(node.id))
    }

    @Test
    fun testMoveSelectedNodesMultiSelect() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(50f, 50f))
        val n2 = state.addNode(Offset(200f, 200f))

        // Multi-select both
        state.selectNode(n1.id, multiSelect = false)
        state.selectNode(n2.id, multiSelect = true)
        assertEquals(setOf(n1.id, n2.id), state.selectedNodeIds)

        state.moveSelectedNodes(Offset(25f, 35f))
        val u1 = state.nodes.first { it.id == n1.id }
        val u2 = state.nodes.first { it.id == n2.id }
        assertEquals(75f, u1.x)
        assertEquals(85f, u1.y)
        assertEquals(225f, u2.x)
        assertEquals(235f, u2.y)
    }

    @Test
    fun testResizeNodeConstraints() {
        val state = CanvasState(CanvasDocument())
        val n = state.addNode(Offset(10f, 10f))
        val initialW = n.width
        val initialH = n.height

        // Expand
        state.resizeNode(n.id, 50f, 60f)
        val expanded = state.nodes.first { it.id == n.id }
        assertEquals(initialW + 50f, expanded.width)
        assertEquals(initialH + 60f, expanded.height)

        // Attempt shrinking below minimum (MIN_WIDTH = 140, MIN_HEIGHT = 90)
        state.resizeNode(n.id, -1000f, -1000f)
        val shrunk = state.nodes.first { it.id == n.id }
        assertEquals(CanvasNode.MIN_WIDTH, shrunk.width)
        assertEquals(CanvasNode.MIN_HEIGHT, shrunk.height)
    }

    @Test
    fun testAddEdgeAndCascadeDeletion() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(0f, 0f))
        val n2 = state.addNode(Offset(300f, 0f))

        val edge = state.addEdge(fromId = n1.id, toId = n2.id, label = "Links to")
        assertNotNull(edge)
        assertEquals(1, state.edges.size)

        // Select and delete n1 -> edge should be automatically removed
        state.selectNode(n1.id)
        state.deleteSelected()

        assertEquals(1, state.nodes.size)
        assertEquals(0, state.edges.size)
    }

    @Test
    fun testEdgeStyleAndColorMutations() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(0f, 0f))
        val n2 = state.addNode(Offset(200f, 0f))
        val edge = state.addEdge(fromId = n1.id, toId = n2.id, label = "Original")!!

        state.updateEdgeLabel(edge.id, "Updated Label")
        state.updateEdgeStyle(edge.id, EdgeStyle.Dashed)
        state.updateEdgeColor(edge.id, NodeColor.Cyan)

        val updated = state.edges.first { it.id == edge.id }
        assertEquals("Updated Label", updated.label)
        assertEquals(EdgeStyle.Dashed, updated.style)
        assertEquals(NodeColor.Cyan, updated.color)
    }

    @Test
    fun testConnectionLifecycleCreatesEdgeAtScreenTarget() {
        val state = CanvasState(CanvasDocument())
        val source = state.addNode(Offset(50f, 60f), width = 120f, height = 100f)
        val target = state.addNode(Offset(350f, 60f), width = 120f, height = 100f)
        state.panBy(Offset(25f, 15f))
        state.zoomAt(1.5f, Offset.Zero)

        val sourceScreen = state.viewport.canvasToScreen(source.center)
        val targetScreen = state.viewport.canvasToScreen(target.center)
        state.beginConnection(source.id, EdgePort.Right, sourceScreen)
        state.moveConnectionPointerBy(targetScreen - sourceScreen)
        val edge = state.finishConnection()

        assertNotNull(edge)
        assertEquals(source.id, edge.fromNodeId)
        assertEquals(target.id, edge.toNodeId)
        assertEquals(EdgePort.Right, edge.fromPort)
        assertNull(state.connectingSourceNodeId)
        assertNull(state.connectingTargetPosition)
    }

    @Test
    fun testCancelledConnectionCannotCreateEdge() {
        val state = CanvasState(CanvasDocument())
        val source = state.addNode(Offset.Zero)

        state.beginConnection(source.id, EdgePort.Auto, Offset(20f, 20f))
        state.cancelConnection()

        assertNull(state.finishConnection())
        assertTrue(state.edges.isEmpty())
    }

    @Test
    fun testEdgeHitTesting() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(0f, 0f), width = 100f, height = 100f)
        val n2 = state.addNode(Offset(400f, 0f), width = 100f, height = 100f)
        val edge = state.addEdge(fromId = n1.id, toId = n2.id, fromPort = EdgePort.Right, toPort = EdgePort.Left)!!

        // Port Right of n1 is at (100, 50), Port Left of n2 is at (400, 50)
        // Midpoint should be around (250, 50)
        val hit = state.findEdgeAt(Offset(250f, 50f), threshold = 20f)
        assertNotNull(hit)
        assertEquals(edge.id, hit.id)

        // Far away point should miss
        val miss = state.findEdgeAt(Offset(250f, 300f), threshold = 20f)
        assertNull(miss)
    }

    @Test
    fun testMarqueeSelection() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(50f, 50f), width = 100f, height = 100f)
        val n2 = state.addNode(Offset(300f, 50f), width = 100f, height = 100f)
        val n3 = state.addNode(Offset(600f, 50f), width = 100f, height = 100f)

        // Marquee covering n1 and n2 only (in screen pixels, default zoom=1, pan=0)
        val screenRect = Rect(0f, 0f, 450f, 200f)
        state.applyMarqueeSelection(screenRect)

        assertEquals(setOf(n1.id, n2.id), state.selectedNodeIds)
        assertFalse(state.selectedNodeIds.contains(n3.id))
    }

    @Test
    fun testViewportFocalPointZoom() {
        val state = CanvasState(CanvasDocument())
        val focalPoint = Offset(400f, 300f)

        // Zoom in by 2x
        state.zoomAt(2.0f, focalPoint)
        assertEquals(2.0f, state.viewport.zoom)

        // Canvas point under focal point before and after should map to the exact same screen coordinate
        val canvasPt = state.viewport.screenToCanvas(focalPoint)
        val backToScreen = state.viewport.canvasToScreen(canvasPt)
        assertEquals(focalPoint.x, backToScreen.x, 0.01f)
        assertEquals(focalPoint.y, backToScreen.y, 0.01f)
    }

    @Test
    fun testToolSelection() {
        val state = CanvasState(CanvasDocument())
        assertEquals(CanvasTool.Select, state.activeTool)

        state.selectTool(CanvasTool.Connect)
        assertEquals(CanvasTool.Connect, state.activeTool)

        state.selectTool(CanvasTool.Pan)
        assertEquals(CanvasTool.Pan, state.activeTool)
    }

    @Test
    fun testUndoRedo() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(10f, 10f), "First")
        val n2 = state.addNode(Offset(20f, 20f), "Second")
        assertEquals(2, state.nodes.size)

        state.undo()
        assertEquals(1, state.nodes.size)

        state.redo()
        assertEquals(2, state.nodes.size)
    }

    @Test
    fun testNodeTransformIsOneUndoableOperation() {
        val state = CanvasState(CanvasDocument())
        val node = state.addNode(Offset(10f, 20f))

        state.beginNodeTransform()
        state.moveSelectedNodes(Offset(5f, 10f))
        state.moveSelectedNodes(Offset(15f, 20f))
        state.endNodeTransform()

        assertEquals(30f, state.nodes.single().x)
        assertEquals(50f, state.nodes.single().y)

        state.undo()

        assertEquals(node.x, state.nodes.single().x)
        assertEquals(node.y, state.nodes.single().y)
    }

    @Test
    fun `edge culling excludes connections wholly outside the viewport`() {
        val state = CanvasState(CanvasDocument())
        val nearA = state.addNode(Offset(10f, 10f), width = 100f, height = 100f)
        val nearB = state.addNode(Offset(400f, 10f), width = 100f, height = 100f)
        val farA = state.addNode(Offset(5_000f, 5_000f), width = 100f, height = 100f)
        val farB = state.addNode(Offset(5_500f, 5_000f), width = 100f, height = 100f)
        val near = state.addEdge(nearA.id, nearB.id)!!
        state.addEdge(farA.id, farB.id)!!

        val visible = state.getVisibleEdges(screenWidth = 1_000f, screenHeight = 800f)

        assertEquals(listOf(near.id), visible.map { it.id })
    }

    @Test
    fun testBulkShapeAndColorUpdatesShareSingleUndoStep() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(0f, 0f), shape = NodeShape.Card, color = NodeColor.Default)
        val n2 = state.addNode(Offset(300f, 0f), shape = NodeShape.Rectangle, color = NodeColor.Indigo)
        state.selectAll()

        state.updateSelectedNodesShape(NodeShape.Diamond)
        assertTrue(state.nodes.all { it.shape == NodeShape.Diamond })

        state.updateSelectedNodesColor(NodeColor.Emerald)
        assertTrue(state.nodes.all { it.color == NodeColor.Emerald })

        // Single undo reverts both nodes' color at once
        state.undo()
        assertEquals(NodeColor.Default, state.nodes.first { it.id == n1.id }.color)
        assertEquals(NodeColor.Indigo, state.nodes.first { it.id == n2.id }.color)

        // Second undo reverts both nodes' shape at once
        state.undo()
        assertEquals(NodeShape.Card, state.nodes.first { it.id == n1.id }.shape)
        assertEquals(NodeShape.Rectangle, state.nodes.first { it.id == n2.id }.shape)
    }

    @Test
    fun testBringToFrontAndSendToBackZOrder() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(0f, 0f))
        val n2 = state.addNode(Offset(50f, 0f))
        val n3 = state.addNode(Offset(100f, 0f))
        assertTrue(n1.zIndex < n2.zIndex && n2.zIndex < n3.zIndex)

        state.selectNode(n1.id)
        state.bringSelectedToFront()
        assertTrue(state.nodes.first { it.id == n1.id }.zIndex > state.nodes.first { it.id == n3.id }.zIndex)

        state.sendSelectedToBack()
        assertTrue(state.nodes.first { it.id == n1.id }.zIndex < state.nodes.first { it.id == n2.id }.zIndex)

        state.undo()
        assertTrue(state.nodes.first { it.id == n1.id }.zIndex > state.nodes.first { it.id == n3.id }.zIndex)
    }

    @Test
    fun testDuplicateSelectedCopiesInternalEdgesAndOffsetsNodes() {
        val state = CanvasState(CanvasDocument())
        val n1 = state.addNode(Offset(100f, 100f), markdown = "# One", color = NodeColor.Cyan, shape = NodeShape.Cylinder)
        val n2 = state.addNode(Offset(400f, 100f), markdown = "# Two")
        val n3 = state.addNode(Offset(700f, 100f), markdown = "# Three")
        state.addEdge(n1.id, n2.id, label = "Internal", style = EdgeStyle.Dashed)
        state.addEdge(n2.id, n3.id, label = "External")

        state.selectNode(n1.id, multiSelect = false)
        state.selectNode(n2.id, multiSelect = true)

        val copies = state.duplicateSelected(Offset(40f, 50f))
        assertEquals(2, copies.size)
        assertEquals(5, state.nodes.size)
        assertEquals(copies.map { it.id }.toSet(), state.selectedNodeIds)
        assertEquals(140f, copies.first { it.markdown == "# One" }.x)
        assertEquals(150f, copies.first { it.markdown == "# One" }.y)
        assertEquals(NodeShape.Cylinder, copies.first { it.markdown == "# One" }.shape)

        // Only the internal edge (n1 -> n2) should be duplicated, not (n2 -> n3)
        assertEquals(3, state.edges.size)
        val copiedEdge = state.edges.last()
        assertEquals("Internal", copiedEdge.label)
        assertEquals(EdgeStyle.Dashed, copiedEdge.style)
        assertTrue(copiedEdge.fromNodeId in state.selectedNodeIds)
        assertTrue(copiedEdge.toNodeId in state.selectedNodeIds)

        // Single undo restores the original 3 nodes and 2 edges
        state.undo()
        assertEquals(3, state.nodes.size)
        assertEquals(2, state.edges.size)
    }

    @Test
    fun testNudgeSelectedNodesAndSpacePanningAndAdditiveMarquee() {
        val state = CanvasState(CanvasDocument())
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)

        val n1 = state.addNode(Offset(50f, 50f), width = 100f, height = 100f)
        val n2 = state.addNode(Offset(400f, 400f), width = 100f, height = 100f)
        assertTrue(state.canUndo)

        // Nudge n2 (currently selected)
        state.nudgeSelectedNodes(Offset(10f, -40f))
        assertEquals(410f, state.nodes.first { it.id == n2.id }.x)
        assertEquals(360f, state.nodes.first { it.id == n2.id }.y)
        state.undo()
        assertTrue(state.canRedo)
        assertEquals(400f, state.nodes.first { it.id == n2.id }.x)
        assertEquals(400f, state.nodes.first { it.id == n2.id }.y)

        // Additive marquee adds n1 while keeping n2 selected
        state.selectNode(n2.id)
        state.applyMarqueeSelection(Rect(0f, 0f, 200f, 200f), additive = true)
        assertEquals(setOf(n1.id, n2.id), state.selectedNodeIds)

        // Temporary Space panning preserves activeTool and ignores while editing
        state.selectTool(CanvasTool.Connect)
        state.updateSpacePanning(true)
        assertEquals(CanvasTool.Pan, state.effectiveTool)
        assertEquals(CanvasTool.Connect, state.activeTool)
        state.updateSpacePanning(false)
        assertEquals(CanvasTool.Connect, state.effectiveTool)

        state.editingNodeId = n1.id
        state.updateSpacePanning(true)
        assertFalse(state.isSpacePanning)
        assertEquals(CanvasTool.Connect, state.effectiveTool)
    }
}
