package com.skaldoria.markdown.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Whether a slide's title was written is recorded by the parser, so renderers never have to
 * infer it from what the title text looks like.
 */
class AuthoredTitleTest {

    @Test
    fun `a heading is an authored title`() {
        val slide = MarkdownSlideParser.parse("# Intro\n\n---\n\n## Architecture\n\n- a").last()
        assertEquals("Architecture", slide.title)
        assertTrue(slide.hasAuthoredTitle)
    }

    @Test
    fun `a heading that starts with the word Slide is still authored`() {
        val slide = MarkdownSlideParser.parse("# Intro\n\n---\n\n## Slide transitions\n\n- fade").last()
        assertEquals("Slide transitions", slide.title)
        assertTrue(slide.hasAuthoredTitle)
    }

    @Test
    fun `a slide without a heading gets a placeholder that is marked as generated`() {
        val slide = MarkdownSlideParser.parse("# Intro\n\n---\n\n```kotlin\nval x = 1\n```").last()
        assertEquals("Slide 2", slide.title)
        assertFalse(slide.hasAuthoredTitle)
    }

    @Test
    fun `an empty document's placeholder title is marked as generated`() {
        assertFalse(MarkdownSlideParser.parse("").single().hasAuthoredTitle)
    }
}
