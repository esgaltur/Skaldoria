package com.skaldoria.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skaldoria.theme.PresentationTheme

/**
 * The glassmorphism design system — faux-glass that renders identically on desktop and web.
 *
 * Compose Multiplatform has no cross-platform backdrop-blur, so "glass" here is built from the
 * cues that read as glass without sampling the backdrop: a translucent fill that lets the
 * [AmbientBackdrop] refract through, a luminous top edge, a soft colored shadow lifting the
 * panel off the background, and a faint sheen. Every color is derived from the active
 * [PresentationTheme], so all twelve presets — light and dark — stay legible and on-brand.
 */
data class GlassStyle(
    val fill: Brush,
    val sheen: Brush,
    val border: Brush,
    val shadowColor: Color,
    val elevation: Dp
)

/** Derives the glass treatment for [theme]; dark glass is more translucent, light glass more opaque. */
fun glassStyle(theme: PresentationTheme): GlassStyle {
    val highlight = Color.White
    return if (theme.isDark) {
        GlassStyle(
            fill = Brush.verticalGradient(
                listOf(theme.surface.copy(alpha = 0.72f), theme.surface.copy(alpha = 0.55f))
            ),
            sheen = Brush.verticalGradient(
                0f to highlight.copy(alpha = 0.07f),
                0.45f to Color.Transparent
            ),
            border = Brush.verticalGradient(
                listOf(highlight.copy(alpha = 0.22f), highlight.copy(alpha = 0.05f))
            ),
            shadowColor = Color.Black.copy(alpha = 0.55f),
            elevation = 14.dp
        )
    } else {
        GlassStyle(
            fill = Brush.verticalGradient(
                listOf(theme.surface.copy(alpha = 0.86f), theme.surface.copy(alpha = 0.70f))
            ),
            sheen = Brush.verticalGradient(
                0f to highlight.copy(alpha = 0.55f),
                0.5f to Color.Transparent
            ),
            border = Brush.verticalGradient(
                listOf(highlight.copy(alpha = 0.95f), theme.primary.copy(alpha = 0.14f))
            ),
            shadowColor = theme.primary.copy(alpha = 0.20f),
            elevation = 12.dp
        )
    }
}

/**
 * Lifts any surface into a glass panel: soft shadow, translucent gradient fill, top sheen and a
 * luminous edge. Apply to a `Row`/`Column`/`Box` in place of a flat `background` + `border`.
 *
 * The sheen is drawn as a background layer (behind content), so text and controls stay crisp.
 */
fun Modifier.glassSurface(
    theme: PresentationTheme,
    shape: Shape = RoundedCornerShape(16.dp),
    elevation: Dp = glassStyle(theme).elevation
): Modifier {
    val glass = glassStyle(theme)
    return this
        .shadow(elevation, shape, clip = false, ambientColor = glass.shadowColor, spotColor = glass.shadowColor)
        .clip(shape)
        .background(glass.fill)
        .background(glass.sheen)
        .border(BorderStroke(1.dp, glass.border), shape)
}

/** A [glassSurface] box with padding, for cards, dialogs and floating panels. */
@Composable
fun GlassPanel(
    theme: PresentationTheme,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    elevation: Dp = glassStyle(theme).elevation,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .glassSurface(theme, shape, elevation)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
        content = content
    )
}
