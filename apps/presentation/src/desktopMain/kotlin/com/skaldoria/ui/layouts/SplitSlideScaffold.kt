package com.skaldoria.ui.layouts

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.FitToCanvas

/**
 * The shape shared by the split layouts: a title band, then the slide's remaining content on the
 * left and its featured element (code, an image) on the right.
 *
 * The left column is the shared [SlideElementFlow], so whatever else the author wrote — a
 * numbered list, a table, a second code block — renders rather than being filtered down to
 * prose and bullets, and it shrinks to fit instead of running off the bottom of the slide.
 *
 * @param remainder the elements not featured, in authored order.
 * @param featuredWeight the right column's share relative to the left column's 1.
 */
@Composable
internal fun SplitSlideScaffold(
    slide: Slide,
    theme: PresentationTheme,
    remainder: List<SlideElement>,
    featuredWeight: Float,
    modifier: Modifier = Modifier,
    featured: @Composable (Modifier) -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 44.dp, vertical = 32.dp)
    ) {
        Text(
            text = slide.title,
            color = theme.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif
        )

        if (!slide.subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = slide.subtitle.orEmpty(),
                color = theme.primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (remainder.isNotEmpty()) {
                FitToCanvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    SlideElementFlow(remainder, theme)
                }
            }
            featured(Modifier.weight(featuredWeight).fillMaxHeight())
        }
    }
}
