package com.skaldoria.canvas

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.skaldoria.canvas.model.CanvasDocument
import com.skaldoria.canvas.model.CanvasNode
import com.skaldoria.canvas.model.CanvasViewport
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.canvas.ui.CanvasTestTags
import com.skaldoria.theme.BuiltinThemes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Touch navigation on the composed board: one finger pans, two fingers pinch-zoom, tap and
 * double-tap keep the mouse contract. These drive real pointer events through the workspace,
 * so they also guard the pass ordering that lets touch claim a gesture before the mouse
 * detectors see it.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class CanvasTouchGestureTest {

    @Test
    fun oneFingerSwipeOnEmptyCanvasPans() = runComposeUiTest {
        val state = CanvasState(CanvasDocument())
        setCanvasContent(state)

        onNodeWithTag(CanvasTestTags.Workspace).performTouchInput {
            down(Offset(400f, 400f))
            moveBy(Offset(60f, 40f))
            up()
        }
        waitForIdle()

        assertEquals(60f, state.viewport.panX, 1f)
        assertEquals(40f, state.viewport.panY, 1f)
    }

    @Test
    fun twoFingerPinchZoomsAboutTheCentroid() = runComposeUiTest {
        val state = CanvasState(CanvasDocument())
        setCanvasContent(state)

        onNodeWithTag(CanvasTestTags.Workspace).performTouchInput {
            down(0, Offset(350f, 300f))
            down(1, Offset(450f, 300f))
            updatePointerTo(0, Offset(300f, 300f))
            updatePointerTo(1, Offset(500f, 300f))
            move()
            up(0)
            up(1)
        }
        waitForIdle()

        assertEquals(2f, state.viewport.zoom, 0.05f)
        // The centroid stayed put: zooming about (400, 300) keeps that screen point's world
        // coordinate fixed.
        val world = state.viewport.screenToCanvas(com.skaldoria.canvas.model.CanvasPoint(400f, 300f))
        assertEquals(400f, world.x, 1f)
        assertEquals(300f, world.y, 1f)
    }

    @Test
    fun pinchOverACardTakesOverWithoutMovingItFurther() = runComposeUiTest {
        val state = CanvasState(
            CanvasDocument(
                nodes = listOf(CanvasNode(id = "a", x = 80f, y = 180f, width = 180f, height = 140f, markdown = "# A")),
                viewport = CanvasViewport()
            )
        )
        setCanvasContent(state)
        val nodeCenter = Offset(170f, 250f)

        onNodeWithTag(CanvasTestTags.Workspace).performTouchInput {
            down(0, nodeCenter)
            moveBy(0, Offset(20f, 10f)) // card drag begins
            down(1, Offset(600f, 500f)) // second finger: pinch claims the stream
            updatePointerTo(0, nodeCenter + Offset(40f, 20f))
            updatePointerTo(1, Offset(700f, 500f))
            move()
            up(0)
            up(1)
        }
        waitForIdle()

        val node = state.nodes.single()
        assertEquals(100f, node.x, 1f, "the card keeps only the pre-pinch drag")
        assertEquals(190f, node.y, 1f)
        assertTrue(state.viewport.zoom > 1f, "the pinch zoomed instead of dragging the card")
    }

    @Test
    fun tapOnACardSelectsIt() = runComposeUiTest {
        val state = CanvasState(
            CanvasDocument(
                nodes = listOf(CanvasNode(id = "a", x = 80f, y = 180f, width = 180f, height = 140f, markdown = "# A")),
                viewport = CanvasViewport()
            )
        )
        setCanvasContent(state)

        onNodeWithTag(CanvasTestTags.node("a")).performTouchInput {
            click(center)
        }
        waitForIdle()

        assertEquals(setOf("a"), state.selectedNodeIds)
    }

    @Test
    fun doubleTapOnEmptyCanvasCreatesACard() = runComposeUiTest {
        val state = CanvasState(CanvasDocument())
        setCanvasContent(state)

        onNodeWithTag(CanvasTestTags.Workspace).performTouchInput {
            down(Offset(500f, 400f))
            up()
            advanceEventTime(100L)
            down(Offset(500f, 400f))
            up()
        }
        waitForIdle()

        assertEquals(1, state.nodes.size)
        assertEquals(500f, state.nodes.single().x, 1f)
        assertEquals(400f, state.nodes.single().y, 1f)
        assertEquals(state.nodes.single().id, state.editingNodeId)
    }

    @Test
    fun clickingACheckboxTogglesTheNodeMarkdown() = runComposeUiTest {
        val state = CanvasState(
            CanvasDocument(
                nodes = listOf(
                    CanvasNode(id = "a", x = 80f, y = 180f, width = 240f, height = 160f, markdown = "- [ ] One\n- [x] Two")
                ),
                viewport = CanvasViewport()
            )
        )
        setCanvasContent(state)

        onNodeWithTag(CanvasTestTags.taskCheckbox("a", 0)).performMouseInput { click() }
        waitForIdle()
        assertEquals("- [x] One\n- [x] Two", state.nodes.single().markdown)

        onNodeWithTag(CanvasTestTags.taskCheckbox("a", 1)).performMouseInput { click() }
        waitForIdle()
        assertEquals("- [x] One\n- [ ] Two", state.nodes.single().markdown)

        // The toggle is an edit: undo restores the previous check state.
        state.undo()
        waitForIdle()
        assertEquals("- [x] One\n- [x] Two", state.nodes.single().markdown)
    }

    @Test
    fun keyboardZoomShortcutsStepAndResetTheView() = runComposeUiTest {
        val state = CanvasState(CanvasDocument())
        setCanvasContent(state)

        assertTrue(state.handleShortcutKey(Key.Equals, isKeyDown = true, isCommand = true, isShift = false))
        assertEquals(1.25f, state.viewport.zoom, 0.001f)

        assertTrue(state.handleShortcutKey(Key.Minus, isKeyDown = true, isCommand = true, isShift = false))
        assertEquals(1f, state.viewport.zoom, 0.001f)

        state.zoomAt(2f, com.skaldoria.canvas.model.CanvasPoint(400f, 300f))
        assertTrue(state.handleShortcutKey(Key.Zero, isKeyDown = true, isCommand = true, isShift = false))
        assertEquals(CanvasViewport(), state.viewport)
    }

    @Test
    fun zoomReadoutResetsTheView() = runComposeUiTest {
        val state = CanvasState(CanvasDocument())
        setCanvasContent(state)
        state.zoomAt(2f, com.skaldoria.canvas.model.CanvasPoint(400f, 300f))
        waitForIdle()

        onNodeWithTag(CanvasTestTags.ZoomReset).assertIsDisplayed()
        onNodeWithTag(CanvasTestTags.ZoomReset).performMouseInput { click() }
        waitForIdle()

        assertEquals(CanvasViewport(), state.viewport)
        assertTrue(state.isDirty, "resetting the view is a document change")
    }

    private fun androidx.compose.ui.test.ComposeUiTest.setCanvasContent(state: CanvasState) {
        setContent {
            CanvasWindowContent(
                state = state,
                theme = BuiltinThemes.SkaldoriaDark,
                onThemeSelected = {}
            )
        }
        waitForIdle()
        onNodeWithTag(CanvasTestTags.Workspace).assertIsDisplayed()
    }
}
