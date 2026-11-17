package com.skaldoria.ui.layouts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.core.presentation.LayoutContentPlanner
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.SlideImage

/** Prose on the left, the slide's first image on the right. */
@Composable
fun SplitTextMediaSlide(
    slide: Slide,
    theme: PresentationTheme,
    modifier: Modifier = Modifier
) {
    val content = remember(slide) { LayoutContentPlanner.plan(slide) }
    val image = content.featuredOf<SlideElement.Image>()

    SplitSlideScaffold(slide, theme, content.remainder, featuredWeight = 1.2f, modifier = modifier) { featuredModifier ->
        // Right: Media Container
        Box(
            modifier = featuredModifier
                .clip(RoundedCornerShape(12.dp))
                .background(theme.surface)
                .border(1.dp, theme.cardBorder, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            // COR-10: actually draw the image. This used to be a placeholder icon plus
            // the URL as text, so `![](diagram.png)` never showed a picture.
            if (image != null && image.url.isNotBlank()) {
                SlideImage(
                    url = image.url,
                    altText = image.altText,
                    theme = theme,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp)
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(20.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = "Slide Media",
                        tint = theme.primary.copy(alpha = 0.7f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Media / Diagram Asset",
                        color = theme.textSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
