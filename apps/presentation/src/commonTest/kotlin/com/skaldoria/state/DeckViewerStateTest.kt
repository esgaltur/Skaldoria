package com.skaldoria.state

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.skaldoria.core.models.AnnotationStroke
import com.skaldoria.core.presentation.HudVisibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeckViewerStateTest {

    @Test
    fun `navigates slides and clears screen blanking on transition`() {
        var reportedIndex = -1
        val state = DeckViewerState(
            initialMarkdown = "# Slide 1\n\n---\n\n# Slide 2\n\n---\n\n# Slide 3",
            onSlideChanged = { reportedIndex = it }
        )

        assertEquals(3, state.slides.size)
        assertEquals(0, state.currentSlideIndex)
        assertFalse(state.hasPrev)
        assertTrue(state.hasNext)

        state.toggleBlackout()
        assertTrue(state.isBlackoutActive)

        state.next()
        assertEquals(1, state.currentSlideIndex)
        assertEquals(1, reportedIndex)
        assertFalse(state.isBlackoutActive)

        state.toggleWhiteout()
        assertTrue(state.isWhiteoutActive)

        state.prev()
        assertEquals(0, state.currentSlideIndex)
        assertEquals(0, reportedIndex)
        assertFalse(state.isWhiteoutActive)

        state.goToSlide(2)
        assertEquals(2, state.currentSlideIndex)
        assertFalse(state.hasNext)
        assertTrue(state.hasPrev)
    }

    @Test
    fun `enforces mutual exclusion between pen laser and magnifier`() {
        val state = DeckViewerState("# One")

        state.toggleLaserPointer()
        assertTrue(state.isLaserPointerActive)

        state.togglePenDrawing()
        assertTrue(state.isPenDrawingActive)
        assertFalse(state.isLaserPointerActive)

        state.toggleMagnifier()
        assertTrue(state.isMagnifierActive)
        assertFalse(state.isPenDrawingActive)

        state.zoomMagnifierBy(2)
        assertEquals(MagnifierZoom.DEFAULT + 2 * MagnifierZoom.STEP, state.magnifierZoom)
    }

    @Test
    fun `records annotations and poll votes per slide`() {
        val state = DeckViewerState("# One\n\n---\n\n# Two")
        val stroke = AnnotationStroke(listOf(Offset(0f, 0f), Offset(10f, 10f)), Color.Red, 4f)

        state.addStroke(stroke)
        assertEquals(1, state.currentSlideStrokes.size)

        state.undoStroke()
        assertTrue(state.currentSlideStrokes.isEmpty())

        state.recordVote(0, 1)
        state.recordVote(0, 1)
        assertEquals(2, state.getVotesForSlide(0)[1])
        assertTrue(state.getVotesForSlide(1).isEmpty())

        val initialTheme = state.currentTheme
        state.cycleTheme()
        assertTrue(state.currentTheme.id != initialTheme.id)

        assertEquals(HudVisibility.DEFAULT, state.hudVisibility)
        state.cycleHudVisibility()
        assertEquals(HudVisibility.DEFAULT.next(), state.hudVisibility)
    }
}
