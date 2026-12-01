package com.skaldoria.canvas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeShader
import com.skaldoria.canvas.model.CanvasViewport
import com.skaldoria.theme.PresentationTheme

/** Grid spacing in canvas units; on screen it scales with the zoom. */
private const val BASE_GRID_SIZE = 32f

/**
 * The infinite dot grid behind the canvas, drawn by [DotGrid] in a single anti-aliased pass.
 * Dot spacing and size follow the zoom, and the grid fades out as the dots close up.
 */
@Composable
fun CanvasBackgroundGrid(
    viewport: CanvasViewport,
    theme: PresentationTheme,
    modifier: Modifier = Modifier
) {
    val gridColor = if (theme.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.Black.copy(alpha = 0.06f)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val spacing = BASE_GRID_SIZE * viewport.zoom
        val visibility = DotGrid.visibility(spacing)
        if (visibility == 0f) return@Canvas

        val shader = DotGrid.shader(
            originX = viewport.panX,
            originY = viewport.panY,
            spacing = spacing,
            radius = (1.5f * viewport.zoom).coerceIn(1f, 3f),
            red = gridColor.red,
            green = gridColor.green,
            blue = gridColor.blue,
            alpha = gridColor.alpha * visibility
        )
        try {
            drawRect(brush = ShaderBrush(shader.asComposeShader()))
        } finally {
            // The drawing holds its own reference to the shader.
            shader.close()
        }
    }
}
