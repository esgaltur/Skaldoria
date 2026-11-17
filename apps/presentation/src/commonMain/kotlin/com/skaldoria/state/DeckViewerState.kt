package com.skaldoria.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.skaldoria.core.annotation.AnnotationLayer
import com.skaldoria.core.deck.DeckDocument
import com.skaldoria.core.deck.SampleDecks
import com.skaldoria.core.deck.SlideNavigator
import com.skaldoria.core.models.AnnotationStroke
import com.skaldoria.core.presentation.HudVisibility
import com.skaldoria.core.presentation.SurfaceOverlay
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideTransition
import com.skaldoria.theme.BuiltinThemes
import com.skaldoria.theme.PresentationTheme

/**
 * Multiplatform [DeckSession] implementation for standalone presentation delivery (such as
 * the WebAssembly browser application in `:skaldoria-web`).
 *
 * Uses the same [DeckDocument], [SlideNavigator], [AnnotationLayer], [SurfaceOverlay], and
 * [MagnifierZoom] collaborators as Desktop's `PresentationState`, without JVM file or socket I/O.
 */
class DeckViewerState(
    initialMarkdown: String = SampleDecks.DEFAULT_SAMPLE_MARKDOWN,
    private val onExitFullscreenRequested: () -> Unit = {},
    private val onSlideChanged: (Int) -> Unit = {}
) : DeckSession {

    private val deck = DeckDocument(initialMarkdown) {
        navigator.clampToDeck()
    }

    private val navigator = SlideNavigator { slides.size }

    private val annotationLayer = AnnotationLayer()

    private val votesBySlide = mutableStateMapOf<Int, Map<Int, Int>>()

    val markdownText: String
        get() = deck.markdown

    override val slides: List<Slide>
        get() = deck.slides

    override val currentSlideIndex: Int
        get() = navigator.currentIndex

    override val currentSlide: Slide?
        get() = slides.getOrNull(currentSlideIndex)

    override val hasNext: Boolean
        get() = navigator.hasNext

    override val hasPrev: Boolean
        get() = navigator.hasPrevious

    override var currentTheme by mutableStateOf<PresentationTheme>(BuiltinThemes.SkaldoriaDark)

    override var transition by mutableStateOf(SlideTransition.FADE)
        private set

    override var hudVisibility by mutableStateOf(HudVisibility.DEFAULT)

    override val gridOverview = SurfaceOverlay()

    override val commandPalette = SurfaceOverlay()

    override var isBlackoutActive by mutableStateOf(false)
        private set

    override var isWhiteoutActive by mutableStateOf(false)
        private set

    override var isLaserPointerActive by mutableStateOf(false)
        private set

    override var isPenDrawingActive by mutableStateOf(false)
        private set

    override var isMagnifierActive by mutableStateOf(false)
        private set

    override var magnifierZoom by mutableStateOf(MagnifierZoom.DEFAULT)
        private set

    override var currentPenColor by mutableStateOf(Color(0xFFFF1744))

    override val currentSlideStrokes: List<AnnotationStroke>
        get() = annotationLayer.strokesFor(currentSlideIndex)

    val availableThemes: List<PresentationTheme>
        get() = BuiltinThemes.publicThemes

    fun updateMarkdown(newMarkdown: String) {
        deck.replaceAll(newMarkdown)
        navigator.reset()
        onSlideChanged(currentSlideIndex)
    }

    override fun next() {
        if (!navigator.next()) return
        clearScreenBlanking()
        onSlideChanged(currentSlideIndex)
    }

    override fun prev() {
        if (!navigator.previous()) return
        clearScreenBlanking()
        onSlideChanged(currentSlideIndex)
    }

    override fun goToSlide(index: Int) {
        if (!navigator.goTo(index)) return
        clearScreenBlanking()
        gridOverview.close()
        onSlideChanged(currentSlideIndex)
    }

    override fun cycleTheme() {
        val themes = availableThemes
        if (themes.isEmpty()) return
        val position = themes.indexOfFirst { it.id == currentTheme.id }
        currentTheme = themes[(position + 1) % themes.size]
    }

    fun selectTheme(theme: PresentationTheme) {
        if (availableThemes.none { it.id == theme.id }) return
        currentTheme = theme
    }

    fun selectTransition(value: SlideTransition) {
        transition = value
    }

    override fun cycleHudVisibility() {
        hudVisibility = hudVisibility.next()
    }

    override fun toggleBlackout() {
        isBlackoutActive = !isBlackoutActive
        if (isBlackoutActive) isWhiteoutActive = false
    }

    override fun toggleWhiteout() {
        isWhiteoutActive = !isWhiteoutActive
        if (isWhiteoutActive) isBlackoutActive = false
    }

    override fun toggleLaserPointer() {
        isLaserPointerActive = !isLaserPointerActive
        if (isLaserPointerActive) isPenDrawingActive = false
    }

    override fun togglePenDrawing() {
        isPenDrawingActive = !isPenDrawingActive
        if (isPenDrawingActive) {
            isLaserPointerActive = false
            isMagnifierActive = false
        }
    }

    override fun toggleMagnifier() {
        isMagnifierActive = !isMagnifierActive
        if (isMagnifierActive) isPenDrawingActive = false
    }

    override fun zoomMagnifierBy(steps: Int) {
        magnifierZoom = MagnifierZoom.step(magnifierZoom, steps)
    }

    override fun addStroke(stroke: AnnotationStroke) =
        annotationLayer.add(currentSlideIndex, stroke)

    override fun undoStroke() =
        annotationLayer.undo(currentSlideIndex)

    override fun clearAnnotations() =
        annotationLayer.clear(currentSlideIndex)

    override fun getVotesForSlide(slideIndex: Int): Map<Int, Int> =
        votesBySlide[slideIndex] ?: emptyMap()

    override fun recordVote(slideIndex: Int, optionIndex: Int, voterKey: String?) {
        val current = votesBySlide[slideIndex] ?: emptyMap()
        votesBySlide[slideIndex] = current + (optionIndex to ((current[optionIndex] ?: 0) + 1))
    }

    override fun exitFullscreen() {
        onExitFullscreenRequested()
    }

    private fun clearScreenBlanking() {
        isBlackoutActive = false
        isWhiteoutActive = false
    }
}
