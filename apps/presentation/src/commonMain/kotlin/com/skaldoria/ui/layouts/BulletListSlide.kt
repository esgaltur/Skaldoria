package com.skaldoria.ui.layouts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.FitToCanvas
import com.skaldoria.ui.components.TaskCheckbox
import com.skaldoria.ui.components.inlineMarkdown

@Composable
fun BulletListSlide(
    slide: Slide,
    theme: PresentationTheme,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 44.dp, vertical = 36.dp)
    ) {
        // Slide Title Header
        Text(
            text = slide.title,
            color = theme.textPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif
        )

        if (!slide.subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = slide.subtitle.orEmpty(),
                color = theme.primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(Modifier.height(24.dp))

        // Content Area — fills the remaining height, and shrinks the bullets to fit when
        // there are more than the slide can hold. A 25-item list previously rendered nine
        // items and silently dropped the rest.
        //
        // FitToCanvas takes the weight(1f) slot; the bullet Column inside it sizes to its
        // own content, which is the shape FitToCanvas requires (see its docs).
        FitToCanvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            modifier = Modifier.fillMaxWidth()
        ) {
            slide.elements.forEach { elem ->
                when (elem) {
                    is SlideElement.BulletList -> {
                        elem.items.forEachIndexed { idx, item ->
                            BulletCard(
                                text = item,
                                depth = elem.depthOf(idx),
                                theme = theme,
                                leading = {
                                    // Bullet Pill
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(theme.badgeBackground),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (elem.isOrdered) "${idx + 1}" else "•",
                                            color = theme.primary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            )
                        }
                    }

                    is SlideElement.TaskList -> {
                        elem.items.forEach { item ->
                            BulletCard(
                                text = item.text,
                                depth = item.depth,
                                theme = theme,
                                textColor = if (item.checked == true) theme.textMuted else theme.textPrimary,
                                leading = {
                                    TaskCheckbox(checked = item.checked, theme = theme, size = 22.dp)
                                }
                            )
                        }
                    }

                    // Bullets are this layout's own card style; everything else — prose, maths,
                    // code, tables, images — keeps its authored place via the shared flow.
                    else -> SlideElementBlock(elem, theme)
                }
            }
        }
        }
    }
}

/** One bullet or task in this layout's card style; [leading] is the bullet pill or checkbox. */
@Composable
private fun BulletCard(
    text: String,
    depth: Int,
    theme: PresentationTheme,
    textColor: Color = theme.textPrimary,
    leading: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 28).dp)
            .clip(RoundedCornerShape(10.dp))
            .background(theme.surface)
            .border(1.dp, theme.cardBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        leading()
        Spacer(Modifier.width(16.dp))
        Text(
            text = inlineMarkdown(text, theme),
            color = textColor,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
