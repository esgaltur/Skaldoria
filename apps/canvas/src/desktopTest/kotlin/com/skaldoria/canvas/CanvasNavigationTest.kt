package com.skaldoria.canvas

import com.skaldoria.canvas.model.CanvasPoint as Offset
import com.skaldoria.canvas.model.CanvasDocument
import com.skaldoria.canvas.model.CanvasViewport
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.canvas.state.WHEEL_PAN_SPEED
import com.skaldoria.canvas.ui.normalizeWheelDelta
import com.skaldoria.canvas.ui.wheelNotchesForMode
import androidx.compose.ui.geometry.Offset as UiOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CanvasNavigationTest {

    @Test
    fun testMouseWheelPansCanvasVertically() {
        val state = CanvasState(CanvasDocument())

        state.panFromWheel(Offset(0f, 1f), horizontal = false)

        assertEquals(0f, state.viewport.panX)
        assertEquals(-WHEEL_PAN_SPEED, state.viewport.panY)
    }

    @Test
    fun testShiftMouseWheelHorizontalPan() {
        val state = CanvasState(CanvasDocument())
        state.panFromWheel(Offset(0f, 1f), horizontal = true)

        assertEquals(-WHEEL_PAN_SPEED, state.viewport.panX)
        assertEquals(0f, state.viewport.panY)
    }

    /**
     * The web bug these guard: Compose/Wasm forwards raw browser wheel pixels (~100/notch,
     * or ~3 lines/notch in Firefox) where desktop sends ~1/notch. Unnormalized, one notch
     * teleported the board 4000px and every zoom step saturated at its clamp.
     */
    @Test
    fun testWebPixelNotchNormalizesToOneWheelNotch() {
        val notches = wheelNotchesForMode(UiOffset(0f, 100f), deltaMode = 0)
        assertEquals(1f, notches.y, 0.001f)

        val state = CanvasState(CanvasDocument())
        state.panFromWheel(Offset(notches.x, notches.y), horizontal = false)
        assertEquals(-WHEEL_PAN_SPEED, state.viewport.panY, 0.001f)
    }

    @Test
    fun testFirefoxLineNotchNormalizesToOneWheelNotch() {
        val notches = wheelNotchesForMode(UiOffset(0f, 3f), deltaMode = 1)
        assertEquals(1f, notches.y, 0.001f)
    }

    @Test
    fun testPageModeAndTrackpadFractionsSurviveNormalization() {
        assertEquals(8f, wheelNotchesForMode(UiOffset(0f, 1f), deltaMode = 2).y, 0.001f)
        // A trackpad pinch arrives as many small pixel deltas; each must stay small, not snap.
        assertEquals(0.05f, wheelNotchesForMode(UiOffset(0f, 5f), deltaMode = 0).y, 0.001f)
    }

    @Test
    fun testDesktopWheelDeltaIsAlreadyNotchUnits() {
        val delta = UiOffset(0f, 1f)
        assertEquals(delta, normalizeWheelDelta(delta))
    }

    @Test
    fun testKeyboardZoomAimsAtTheViewportCenter() {
        val state = CanvasState(CanvasDocument())
        state.viewportSize = androidx.compose.ui.geometry.Size(800f, 600f)
        val center = Offset(400f, 300f)
        val worldBefore = state.viewport.screenToCanvas(center)

        state.zoomAtViewportCenter(1.25f)

        assertTrue(state.viewport.zoom > 1f)
        val worldAfter = state.viewport.screenToCanvas(center)
        assertEquals(worldBefore.x, worldAfter.x, 0.001f)
        assertEquals(worldBefore.y, worldAfter.y, 0.001f)
    }

    @Test
    fun testMiddleMouseDragPanning() {
        val state = CanvasState(CanvasDocument())
        state.panBy(Offset(120f, -85f))

        assertEquals(120f, state.viewport.panX)
        assertEquals(-85f, state.viewport.panY)
    }

    @Test
    fun testCtrlMouseWheelFocalZoomPreservesPointerCoordinate() {
        val state = CanvasState(CanvasDocument())
        val mousePos = Offset(640f, 400f)

        // Find world position under cursor before zoom
        val worldBefore = state.viewport.screenToCanvas(mousePos)

        // Zoom in by factor 1.25
        state.zoomFromWheel(-1f, mousePos)
        assertTrue(state.viewport.zoom > 1f)

        // World position under cursor after zoom must remain identical
        val worldAfter = state.viewport.screenToCanvas(mousePos)
        assertEquals(worldBefore.x, worldAfter.x, 0.001f)
        assertEquals(worldBefore.y, worldAfter.y, 0.001f)
    }

    @Test
    fun testZoomClamping() {
        val state = CanvasState(CanvasDocument())
        val center = Offset(500f, 500f)

        // Zoom out beyond minimum
        state.zoomAt(0.01f, center)
        assertEquals(CanvasViewport.MIN_ZOOM, state.viewport.zoom)

        // Zoom in beyond maximum
        state.zoomAt(1000f, center)
        assertEquals(CanvasViewport.MAX_ZOOM, state.viewport.zoom)
    }

    @Test
    fun testZoomToFitCalculatesCorrectBoundingBox() {
        val state = CanvasState(CanvasDocument())
        state.addNode(Offset(100f, 100f), width = 200f, height = 100f)
        state.addNode(Offset(500f, 400f), width = 200f, height = 100f)

        state.zoomToFit(screenWidth = 1200f, screenHeight = 800f)

        // All nodes should now be inside screen coordinates [0..1200, 0..800]
        state.nodes.forEach { node ->
            val screenTopLeft = state.viewport.canvasToScreen(Offset(node.x, node.y))
            val screenBottomRight = state.viewport.canvasToScreen(Offset(node.x + node.width, node.y + node.height))

            assertTrue(screenTopLeft.x >= 0f, "Node ${node.id} left edge is out of bounds: ${screenTopLeft.x}")
            assertTrue(screenTopLeft.y >= 0f, "Node ${node.id} top edge is out of bounds: ${screenTopLeft.y}")
            assertTrue(screenBottomRight.x <= 1200f, "Node ${node.id} right edge is out of bounds: ${screenBottomRight.x}")
            assertTrue(screenBottomRight.y <= 800f, "Node ${node.id} bottom edge is out of bounds: ${screenBottomRight.y}")
        }
    }
}
