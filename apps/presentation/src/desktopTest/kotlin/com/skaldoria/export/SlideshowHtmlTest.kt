package com.skaldoria.export

import com.skaldoria.PresentationStateTestBase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SlideshowHtmlTest : PresentationStateTestBase() {

    private val markdown = """
        # Welcome to Skaldoria
        ### Ultra-smooth Presentations
        1. High performance
        2. Pure Markdown

        ---

        ## Code Architecture
        ```kotlin
        fun render() = println("120 FPS")
        ```
    """.trimIndent()

    @Test
    fun `the slideshow carries every slide, escaped, with keyboard navigation`() {
        val html = SlideshowHtml.generate(presentationState(initialMarkdown = markdown))

        assertTrue(html.contains("<!DOCTYPE html>"))
        assertTrue(html.contains("Welcome to Skaldoria"))
        assertTrue(html.contains("Ultra-smooth Presentations"))
        assertTrue(html.contains("fun render() = println(&quot;120 FPS&quot;)"), "code must be escaped")
        assertTrue(html.contains("showSlide(current + 1)"), "keyboard navigation script")
        assertEquals(2, Regex("<section class='slide").findAll(html).count())
    }

    @Test
    fun `OUT-01 the slideshow loads nothing from the network`() {
        val html = SlideshowHtml.generate(presentationState(initialMarkdown = markdown))

        assertFalse(html.contains("cdn.jsdelivr"), "the slideshow must not depend on a CDN")
        assertFalse(Regex("""<(script|link)[^>]+(src|href)=['"]https?://""").containsMatchIn(html))
    }

    @Test
    fun `EXP-1 theme colours are converted from the colour channels, not the packed value`() {
        val state = presentationState(initialMarkdown = markdown)
        val html = SlideshowHtml.generate(state)

        assertTrue(html.contains(SlideHtml.cssHex(state.currentTheme.background)), "background colour")
    }

    @Test
    fun `a numbered list stays numbered`() {
        val html = SlideshowHtml.generate(presentationState(initialMarkdown = markdown))

        assertTrue(html.contains("<ol><li>High performance</li><li>Pure Markdown</li></ol>"))
    }

    @Test
    fun `task lists export as disabled checkboxes with their check state`() {
        val html = SlideshowHtml.generate(
            presentationState(initialMarkdown = "# Plan\n\n- [ ] Ship it\n- [x] Tests")
        )

        assertTrue(html.contains("<ul class='task-list'>"), "task list marker class")
        assertTrue(html.contains("<input type='checkbox' disabled /> Ship it"), "open task")
        assertTrue(html.contains("<input type='checkbox' checked disabled /> Tests"), "done task")
    }

    @Test
    fun `nested lists export as genuinely nested markup`() {
        val html = SlideshowHtml.generate(
            presentationState(initialMarkdown = "# T\n\n- Parent\n  - Child\n- Sibling")
        )

        assertTrue(
            html.contains("<ul><li>Parent<ul><li>Child</li></ul></li><li>Sibling</li></ul>"),
            "a child list must live inside its parent <li>"
        )
    }

    @Test
    fun `EXP-2 escaping covers every character that can break out of markup`() {
        assertEquals(
            "&lt;script&gt;alert(&#39;Hello &amp; &quot;World&quot;&#39;)&lt;/script&gt;",
            SlideHtml.escape("<script>alert('Hello & \"World\"')</script>")
        )
    }
}
