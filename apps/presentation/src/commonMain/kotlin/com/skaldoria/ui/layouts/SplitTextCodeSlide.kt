package com.skaldoria.ui.layouts

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.skaldoria.core.presentation.LayoutContentPlanner
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.CodeBlockView

/** Prose on the left, the slide's first code block on the right. */
@Composable
fun SplitTextCodeSlide(
    slide: Slide,
    theme: PresentationTheme,
    modifier: Modifier = Modifier
) {
    val content = remember(slide) { LayoutContentPlanner.plan(slide) }
    val code = content.featuredOf<SlideElement.CodeBlock>()

    SplitSlideScaffold(slide, theme, content.remainder, featuredWeight = 1.3f, modifier = modifier) { featuredModifier ->
        if (code != null) {
            Box(modifier = featuredModifier) {
                CodeBlockView(
                    code = code.code,
                    language = code.language,
                    highlightedLines = code.highlightedLines,
                    theme = theme
                )
            }
        }
    }
}
