package com.skaldoria.canvas

import com.skaldoria.canvas.ui.DotGrid
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DotGridTest {
    private val size = 64

    /** A rendered grid's pixels as unpremultiplied ARGB, read by (x, y). */
    private class Pixels(private val argb: IntArray, private val width: Int) {
        operator fun get(x: Int, y: Int): Int = argb[y * width + x]
        fun alpha(x: Int, y: Int): Int = Color.getA(this[x, y])
    }

    /** Renders dots 32 px apart, one centred at (16, 16), in the given straight-alpha colour. */
    private fun render(
        radius: Float = 3f,
        red: Float = 1f,
        green: Float = 1f,
        blue: Float = 1f,
        alpha: Float = 1f
    ): Pixels = Surface.makeRasterN32Premul(size, size).use { surface ->
        DotGrid.shader(16f, 16f, 32f, radius, red, green, blue, alpha).use { shader ->
            Paint().use { paint ->
                paint.shader = shader
                surface.canvas.drawRect(Rect.makeWH(size.toFloat(), size.toFloat()), paint)
            }
        }
        Bitmap().use { bitmap ->
            bitmap.allocN32Pixels(size, size)
            surface.readPixels(bitmap, 0, 0)
            Pixels(IntArray(size * size) { bitmap.getColor(it % size, it / size) }, size)
        }
    }

    private fun assertNear(expected: Int, actual: Int, what: String) =
        assertTrue(abs(expected - actual) <= 1, "$what: expected about $expected, was $actual")

    @Test
    fun `a dot is solid at its centre and empty between dots`() {
        val pixels = render()
        assertEquals(255, pixels.alpha(16, 16), "dot centre")
        assertEquals(0, pixels.alpha(32, 16), "halfway between two dots")
        assertEquals(0, pixels.alpha(32, 32), "the middle of a cell")
    }

    @Test
    fun `a dot's edge is partly covered instead of stepped`() {
        val pixels = render()
        // Pixel (18, 16) samples at (18.5, 16.5), about 2.55 px from the centre of a 3 px dot.
        val edge = pixels.alpha(18, 16)
        assertTrue(edge in 1..254, "the edge pixel should be partly covered, was $edge")
        assertTrue(pixels.alpha(17, 16) >= edge, "coverage should fall off towards the edge")
        assertEquals(0, pixels.alpha(20, 16), "beyond the edge")
    }

    @Test
    fun `dots repeat at the spacing in every direction from the origin`() {
        val pixels = render()
        for ((x, y) in listOf(16 to 16, 48 to 16, 16 to 48, 48 to 48)) {
            assertEquals(255, pixels.alpha(x, y), "dot at ($x, $y)")
        }
    }

    @Test
    fun `a translucent dot keeps its colour`() {
        // Orange at half opacity. Passing the colour without premultiplying it would read back
        // as yellow here, and as a too-bright grid on screen.
        val centre = render(red = 1f, green = 0.5f, blue = 0f, alpha = 0.5f)[16, 16]
        assertNear(128, Color.getA(centre), "alpha")
        assertNear(255, Color.getR(centre), "red")
        assertNear(128, Color.getG(centre), "green")
        assertEquals(0, Color.getB(centre), "blue")
    }

    @Test
    fun `the grid fades in as the dots spread out instead of popping in`() {
        assertEquals(0f, DotGrid.visibility(DotGrid.MIN_SPACING))
        assertEquals(1f, DotGrid.visibility(DotGrid.FULL_SPACING))
        val halfway = DotGrid.visibility((DotGrid.MIN_SPACING + DotGrid.FULL_SPACING) / 2)
        assertTrue(halfway > 0f && halfway < 1f, "between the thresholds the grid is partly visible, was $halfway")
    }
}
