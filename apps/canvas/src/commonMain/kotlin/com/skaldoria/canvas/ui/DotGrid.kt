package com.skaldoria.canvas.ui

import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader

/**
 * The canvas grid's dots, drawn with analytic anti-aliasing in a single pass.
 *
 * Every pixel measures its distance to the nearest dot centre and turns it into coverage: full
 * inside the radius, none beyond it, and a linear ramp across the one pixel the edge crosses. That
 * ramp is the exact area a pixel-wide box filter sees of the disc's edge, so dots stay smooth at any
 * zoom and hold still while panning. The cost is one draw per frame however many dots are visible;
 * drawing each dot as its own circle took thousands of draws per frame when zoomed out.
 */
internal object DotGrid {
    /** Spacing in pixels below which dots merge into noise and the grid is not drawn. */
    const val MIN_SPACING = 8f

    /** Spacing in pixels from which the grid is fully visible; it fades in between the two. */
    const val FULL_SPACING = 16f

    private val effect: RuntimeEffect by lazy { RuntimeEffect.makeForShader(SKSL) }

    /** How visible the grid is at [spacing]: 0 below [MIN_SPACING], 1 from [FULL_SPACING]. */
    fun visibility(spacing: Float): Float =
        ((spacing - MIN_SPACING) / (FULL_SPACING - MIN_SPACING)).coerceIn(0f, 1f)

    /**
     * Dots [spacing] pixels apart with one centred at ([originX], [originY]), each [radius] pixels,
     * in the straight-alpha colour [red], [green], [blue], [alpha]. The caller closes the shader.
     */
    fun shader(
        originX: Float,
        originY: Float,
        spacing: Float,
        radius: Float,
        red: Float,
        green: Float,
        blue: Float,
        alpha: Float
    ): Shader {
        require(spacing > 0f) { "Grid spacing must be positive" }
        val builder = RuntimeShaderBuilder(effect)
        try {
            builder.uniform("origin", originX, originY)
            builder.uniform("spacing", spacing)
            builder.uniform("radius", radius)
            // Runtime shaders return premultiplied colour.
            builder.uniform("color", red * alpha, green * alpha, blue * alpha, alpha)
            return builder.makeShader()
        } finally {
            builder.close()
        }
    }

    private const val SKSL = """
        uniform float2 origin;
        uniform float spacing;
        uniform float radius;
        uniform float4 color;

        half4 main(float2 pixel) {
            // Offset from the dot at this cell's corner, then to the nearest of the four corners.
            float2 cell = mod(pixel - origin, spacing);
            float distance = length(min(cell, spacing - cell));
            // Coverage of a one-pixel box filter across the disc's edge.
            float coverage = clamp(radius - distance + 0.5, 0.0, 1.0);
            return half4(color * coverage);
        }
    """
}
