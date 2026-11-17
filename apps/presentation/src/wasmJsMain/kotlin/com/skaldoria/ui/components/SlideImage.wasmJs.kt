package com.skaldoria.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.skaldoria.theme.PresentationTheme

@Composable
actual fun SlideImage(
    url: String,
    altText: String,
    theme: PresentationTheme,
    modifier: Modifier,
    contentScale: ContentScale
) {
    val reason = if (url.isBlank()) "Empty image path" else "Image ($url)"
    SlideImageFailure(altText = altText, reason = reason, theme = theme, modifier = modifier)
}
