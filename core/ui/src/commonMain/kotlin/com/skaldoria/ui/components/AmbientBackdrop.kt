package com.skaldoria.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.skaldoria.theme.PresentationTheme

/**
 * The ambient backdrop the glass chrome floats over: the theme background washed with a soft
 * vertical tint and two large radial "aurora" glows in the brand colors.
 *
 * The glows are radial gradients, not blurred bitmaps — they read as soft light at a fraction of
 * the cost, draw hardware-accelerated, and need no backdrop sampling (which Compose cannot do
 * cross-platform). This is what gives the translucent [glassSurface] panels something to
 * refract, so they read as glass rather than as flat semi-transparent rectangles.
 *
 * Static by design: a drifting animation would recompose every frame behind the whole studio.
 */
@Composable
fun AmbientBackdrop(theme: PresentationTheme, modifier: Modifier = Modifier) {
    val glowAlpha = if (theme.isDark) 0.20f else 0.12f
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(theme.background)
        drawRect(
            Brush.verticalGradient(
                listOf(theme.surface.copy(alpha = 0.35f), theme.background)
            )
        )

        val radius = size.maxDimension * 0.7f
        val primaryCenter = Offset(size.width * 0.12f, size.height * 0.05f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.primary.copy(alpha = glowAlpha), Color.Transparent),
                center = primaryCenter,
                radius = radius
            ),
            center = primaryCenter,
            radius = radius
        )

        val accentCenter = Offset(size.width * 0.92f, size.height * 0.98f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.accent.copy(alpha = glowAlpha * 0.85f), Color.Transparent),
                center = accentCenter,
                radius = radius
            ),
            center = accentCenter,
            radius = radius
        )
    }
}
