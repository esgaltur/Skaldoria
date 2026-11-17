package com.skaldoria.ui.layouts

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.core.presentation.LayoutContentPlanner
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.CodeBlockView

@Composable
fun FullCodeSlide(
    slide: Slide,
    theme: PresentationTheme,
    modifier: Modifier = Modifier
) {
    val content = remember(slide) { LayoutContentPlanner.plan(slide) }
    // `layout: code` over a slide that also has prose: the split layout is this one with room
    // for the rest, so the prose is shown rather than discarded.
    if (content.remainder.isNotEmpty()) {
        SplitTextCodeSlide(slide, theme, modifier)
        return
    }
    val codeElem = content.featuredOf<SlideElement.CodeBlock>()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 44.dp, vertical = 32.dp)
    ) {
        if (slide.hasAuthoredTitle && slide.title.isNotBlank()) {
            Text(
                text = slide.title,
                color = theme.textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif
            )
            Spacer(Modifier.height(16.dp))
        }

        if (codeElem != null) {
            CodeBlockView(
                code = codeElem.code,
                language = codeElem.language,
                highlightedLines = codeElem.highlightedLines,
                theme = theme,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
