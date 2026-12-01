package com.skaldoria.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.theme.PresentationTheme

/**
 * Renders a slide image, or an explicit failure state.
 *
 * COR-10. Loading happens off the UI thread and results are cached; a failure shows what
 * went wrong rather than a blank box, because a silently missing image on a projector is
 * the worst outcome for an author.
 */
@Composable
expect fun SlideImage(
    url: String,
    altText: String,
    theme: PresentationTheme,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit
)

internal expect fun preloadSlideImage(url: String, baseDir: com.skaldoria.platform.LocalFile?)

@Composable
internal fun SlideImageFailure(
    altText: String,
    reason: String,
    theme: PresentationTheme,
    modifier: Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(theme.surface)
            .border(1.dp, theme.cardBorder, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(20.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BrokenImage,
                contentDescription = null,
                tint = theme.textMuted,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(10.dp))
            if (altText.isNotBlank()) {
                Text(
                    text = altText,
                    color = theme.textSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text = reason,
                color = theme.textMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center
            )
        }
    }
}
