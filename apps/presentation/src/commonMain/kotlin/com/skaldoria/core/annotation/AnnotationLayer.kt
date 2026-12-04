package com.skaldoria.core.annotation

import androidx.compose.runtime.mutableStateMapOf
import com.skaldoria.core.models.AnnotationStroke

/**
 * Pen strokes drawn over the deck, kept per slide.
 *
 * F-11: extracted from `PresentationState`. Annotations have no relationship to parsing,
 * navigation, the companion server or the talk clock; they were simply in the same class as
 * everything else.
 *
 * Strokes are deliberately **not** persisted: they belong to one delivery of the talk, not to
 * the deck.
 */
class AnnotationLayer {

    /**
     * Each change replaces the slide's list rather than editing it. The map can observe an entry
     * being replaced but not a list it holds changing, so editing in place reached the audience
     * window with a slide's first stroke only, and never with an undo.
     */
    private val strokesBySlide = mutableStateMapOf<Int, List<AnnotationStroke>>()

    fun strokesFor(slideIndex: Int): List<AnnotationStroke> = strokesBySlide[slideIndex].orEmpty()

    fun add(slideIndex: Int, stroke: AnnotationStroke) {
        strokesBySlide[slideIndex] = strokesFor(slideIndex) + stroke
    }

    fun undo(slideIndex: Int) {
        val strokes = strokesBySlide[slideIndex] ?: return
        if (strokes.isNotEmpty()) strokesBySlide[slideIndex] = strokes.dropLast(1)
    }

    fun clear(slideIndex: Int) {
        strokesBySlide.remove(slideIndex)
    }
}
