package com.skaldoria.state

import androidx.compose.ui.graphics.Color
import com.skaldoria.core.models.AnnotationStroke
import com.skaldoria.core.presentation.HudVisibility
import com.skaldoria.core.presentation.SurfaceOverlay
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideTransition
import com.skaldoria.theme.PresentationTheme

/**
 * The delivery surface contract consumed by [com.skaldoria.ui.screens.FullscreenDeck],
 * [com.skaldoria.ui.components.SlideAnnotationOverlay],
 * [com.skaldoria.ui.components.SlideGridOverviewDialog],
 * [com.skaldoria.ui.components.CommandPalette], and [com.skaldoria.ui.DeckKeyHandler].
 *
 * Implemented by `PresentationState` on Desktop (which adds authoring, file I/O, companion
 * server, and speaker console state) and by [DeckViewerState] in `commonMain` (which drives
 * standalone deck viewers such as `:skaldoria-web`).
 */
interface DeckSession {
    val slides: List<Slide>
    val currentSlideIndex: Int
    val currentSlide: Slide?
    val hasNext: Boolean
    val hasPrev: Boolean
    val currentTheme: PresentationTheme
    val transition: SlideTransition
    val hudVisibility: HudVisibility
    val gridOverview: SurfaceOverlay
    val commandPalette: SurfaceOverlay
    val isBlackoutActive: Boolean
    val isWhiteoutActive: Boolean
    val isLaserPointerActive: Boolean
    val isPenDrawingActive: Boolean
    val isMagnifierActive: Boolean
    val magnifierZoom: Float
    val currentPenColor: Color
    val currentSlideStrokes: List<AnnotationStroke>

    fun next()
    fun prev()
    fun goToSlide(index: Int)
    fun cycleTheme()
    fun cycleHudVisibility()
    fun toggleBlackout()
    fun toggleWhiteout()
    fun toggleLaserPointer()
    fun togglePenDrawing()
    fun toggleMagnifier()
    fun zoomMagnifierBy(steps: Int)
    fun addStroke(stroke: AnnotationStroke)
    fun undoStroke()
    fun clearAnnotations()
    fun getVotesForSlide(slideIndex: Int): Map<Int, Int>
    fun recordVote(slideIndex: Int, optionIndex: Int, voterKey: String? = null)
    fun exitFullscreen()
}
