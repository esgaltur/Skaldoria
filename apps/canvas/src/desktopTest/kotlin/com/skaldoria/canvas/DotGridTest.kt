package com.skaldoria.canvas

import com.skaldoria.canvas.ui.DotGrid
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DotGridTest {
    private val size = 64

    /** Renders opaque white dots 32 px apart, one centred at (16, 16), and returns each pixel's alpha. */
    private fun renderAlpha(radius: Float = 3f): (Int, Int) -> Int {
        val surface = Surface.makeRasterN32Premul(size, size)
        val shader = DotGrid.shader(16f, 16f, 32f, radius, 1f, 1f, 1f, 1f)
        try {
            Paint().use { paint ->
                paint.shader = shader
                surface.canvas.drawRect(Rect.makeWH(size.toFloat(), size.toFloat()), paint)
            }
        } finally {
            shader.close()
        }
        val bitmap = Bitmap().apply { allocN32Pixels(size, size) }
        surface.readPixels(bitmap, 0, 0)
        surface.close()
        return { x, y -> (bitmap.getColor(x, y) ushr 24) and 0xFF }
    }

    @Test
    fun `a dot is solid at its centre and empty between dots`() {
        val alpha = renderAlpha()
        assertEquals(255, alpha(16, 16), "dot centre")
        assertEquals(255, alpha(48, 48), "the next dot along both axes")
        assertEquals(0, alpha(32, 16), "halfway between two dots")
        assertEquals(0, alpha(32, 32), "the middle of a cell")
    }

    @Test
    fun `a dot's edge is partly covered instead of stepped`() {
        val alpha = renderAlpha()
        // Pixel (18, 16) samples at (18.5, 16.5), about 2.55 px from the centre of a 3 px dot.
        val edge = alpha(18, 16)
        assertTrue(edge in 1..254, "the edge pixel should be partly covered, was $edge")
        assertTrue(alpha(17, 16) >= edge, "coverage should fall off towards the edge")
        assertEquals(0, alpha(20, 16), "beyond the edge")
    }

    @Test
    fun `dots repeat at the spacing in every direction from the origin`() {
        val alpha = renderAlpha()
        for ((x, y) in listOf(16 to 16, 48 to 16, 16 to 48, 48 to 48)) {
            assertEquals(255, alpha(x, y), "dot at ($x, $y)")
        }
    }

    @Test
    fun `the grid fades in as the dots spread out instead of popping in`() {
        assertEquals(0f, DotGrid.visibility(DotGrid.MIN_SPACING))
        assertEquals(1f, DotGrid.visibility(DotGrid.FULL_SPACING))
        val halfway = DotGrid.visibility((DotGrid.MIN_SPACING + DotGrid.FULL_SPACING) / 2)
        assertTrue(halfway > 0f && halfway < 1f, "between the thresholds the grid is partly visible, was $halfway")
    }
}
