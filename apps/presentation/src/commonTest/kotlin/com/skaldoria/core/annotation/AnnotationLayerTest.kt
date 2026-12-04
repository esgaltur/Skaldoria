package com.skaldoria.core.annotation

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.skaldoria.core.models.AnnotationStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnnotationLayerTest {
    private val stroke = AnnotationStroke(listOf(Offset(0f, 0f), Offset(10f, 10f)), Color.Red, 4f)

    /**
     * Whether [change] tells whoever shows [slide]'s strokes, such as the audience window, to draw
     * them again. Compose redraws only what reads observable state that a change wrote to.
     */
    private fun AnnotationLayer.announces(slide: Int, change: AnnotationLayer.() -> Unit): Boolean {
        val watched = mutableSetOf<Any>()
        Snapshot.observe(readObserver = { watched += it }) { strokesFor(slide) }
        var announced = false
        val observer = Snapshot.registerApplyObserver { written, _ -> if (written.any(watched::contains)) announced = true }
        try {
            change()
            Snapshot.sendApplyNotifications()
        } finally {
            observer.dispose()
        }
        return announced
    }

    @Test
    fun `every stroke and every undo reaches whoever shows the slide`() {
        val layer = AnnotationLayer()

        assertTrue(layer.announces(0) { add(0, stroke) }, "the first stroke on a slide")
        assertTrue(layer.announces(0) { add(0, stroke) }, "a second stroke on the same slide")
        assertTrue(layer.announces(0) { undo(0) }, "undo")
        assertTrue(layer.announces(0) { clear(0) }, "clear")
    }

    @Test
    fun `strokes are kept per slide and undone newest first`() {
        val layer = AnnotationLayer()
        val second = stroke.copy(color = Color.Blue)

        layer.add(0, stroke)
        layer.add(0, second)
        layer.add(1, stroke)
        layer.undo(0)

        assertEquals(listOf(stroke), layer.strokesFor(0))
        assertEquals(listOf(stroke), layer.strokesFor(1))
        layer.clear(0)
        assertEquals(emptyList(), layer.strokesFor(0))
    }
}
