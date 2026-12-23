package com.skaldoria.ui.components

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.skaldoria.theme.BuiltinThemes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InlineMarkdownTest {

    private val theme = BuiltinThemes.SkaldoriaDark

    @Test
    fun testPlainTextIsUnchanged() {
        val result = inlineMarkdown("Just a plain sentence.", theme)
        assertEquals("Just a plain sentence.", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }

    @Test
    fun testBoldAsterisksStripsMarkersAndAppliesWeight() {
        val result = inlineMarkdown("A **bold** word", theme)
        assertEquals("A bold word", result.text)
        val span = result.spanStyles.single()
        assertEquals(FontWeight.Bold, span.item.fontWeight)
        assertEquals("bold", result.text.substring(span.start, span.end))
    }

    @Test
    fun testBoldUnderscores() {
        val result = inlineMarkdown("__strong__", theme)
        assertEquals("strong", result.text)
        assertEquals(FontWeight.Bold, result.spanStyles.single().item.fontWeight)
    }

    @Test
    fun testItalic() {
        val result = inlineMarkdown("an *emphasised* term", theme)
        assertEquals("an emphasised term", result.text)
        assertEquals(FontStyle.Italic, result.spanStyles.single().item.fontStyle)
    }

    @Test
    fun testNestedItalicInsideBold() {
        val result = inlineMarkdown("**bold and *italic* end**", theme)
        assertEquals("bold and italic end", result.text)
        assertTrue(result.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(result.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test
    fun testInlineCodeIsLiteral() {
        val result = inlineMarkdown("call `render(**x**)` now", theme)
        // Markers inside code are preserved literally.
        assertEquals("call render(**x**) now", result.text)
    }

    @Test
    fun testUnterminatedMarkerIsLeftAsIs() {
        val result = inlineMarkdown("2 ** 3 = 8", theme)
        assertEquals("2 ** 3 = 8", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }

    @Test
    fun testLinkStripsSyntaxAndCarriesTheTarget() {
        val result = inlineMarkdown("See [the docs](https://example.com/docs) now", theme)
        assertEquals("See the docs now", result.text)
        val link = result.getLinkAnnotations(0, result.text.length).single()
        assertEquals("https://example.com/docs", (link.item as LinkAnnotation.Url).url)
        assertEquals("the docs", result.text.substring(link.start, link.end))
    }

    @Test
    fun testLinkLabelKeepsNestedEmphasis() {
        val result = inlineMarkdown("[**bold** label](https://example.com)", theme)
        assertEquals("bold label", result.text)
        assertTrue(result.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertEquals(1, result.getLinkAnnotations(0, result.text.length).size)
    }

    @Test
    fun testUnsafeAndRelativeTargetsStayLiteral() {
        for (target in listOf("javascript:alert(1)", "data:text/html,x", "page.md", "file:///etc/passwd")) {
            val raw = "[click]($target)"
            val result = inlineMarkdown(raw, theme)
            assertEquals(raw, result.text, "$target must not become a live link")
            assertTrue(result.getLinkAnnotations(0, result.text.length).isEmpty())
        }
    }

    @Test
    fun testMailtoIsALink() {
        val result = inlineMarkdown("[mail](mailto:a@b.c)", theme)
        assertEquals("mail", result.text)
        assertEquals(1, result.getLinkAnnotations(0, result.text.length).size)
    }
}
