package com.skaldoria.canvas

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.skaldoria.canvas.ui.CanvasFormattingAction
import com.skaldoria.canvas.ui.CanvasMarkdownVisualTransformation
import com.skaldoria.canvas.ui.applyCanvasFormatting
import com.skaldoria.canvas.ui.applySmartListContinuation
import com.skaldoria.theme.BuiltinThemes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Unit tests for Whimsical inline WYSIWYG transformation, formatting helpers, and smart list continuation. */
class CanvasInlineEditorTest {

    private val theme = BuiltinThemes.SkaldoriaDark

    @Test
    fun visualModeHidesHeadingAndInlineMarkersWithValidOffsetMapping() {
        val raw = "## Auth Service\nHandles **OAuth** and `JWT`\n- Validates tokens"
        val transformed = CanvasMarkdownVisualTransformation(
            theme = theme,
            cursorIndex = raw.length,
            isVisualMode = true
        ).filter(AnnotatedString(raw))

        assertEquals("Auth Service\nHandles OAuth and JWT\n• Validates tokens", transformed.text.text)

        // Verify bold span exists on "OAuth"
        val boldStart = transformed.text.text.indexOf("OAuth")
        assertTrue(
            transformed.text.spanStyles.any {
                it.start == boldStart && it.end == boldStart + 5 && it.item.fontWeight == FontWeight.Bold
            },
            "Expected Bold span on OAuth"
        )

        // Verify OffsetMapping stays strictly in bounds for every original & transformed offset
        val transLen = transformed.text.text.length
        for (i in 0..raw.length) {
            val t = transformed.offsetMapping.originalToTransformed(i)
            assertTrue(t in 0..transLen, "originalToTransformed($i) = $t out of 0..$transLen")
        }
        for (j in 0..transLen) {
            val o = transformed.offsetMapping.transformedToOriginal(j)
            assertTrue(o in 0..raw.length, "transformedToOriginal($j) = $o out of 0..${raw.length}")
        }
    }

    @Test
    fun visualModeRevealsInlineDelimitersOnlyWhenCaretIsInsideSpan() {
        val raw = "Check **status** now"
        val insideBold = raw.indexOf("status") + 2

        val revealed = CanvasMarkdownVisualTransformation(
            theme = theme,
            cursorIndex = insideBold,
            isVisualMode = true
        ).filter(AnnotatedString(raw))
        assertEquals("Check **status** now", revealed.text.text)

        val folded = CanvasMarkdownVisualTransformation(
            theme = theme,
            cursorIndex = raw.length,
            isVisualMode = true
        ).filter(AnnotatedString(raw))
        assertEquals("Check status now", folded.text.text)
    }

    @Test
    fun visualModePreservesFencedCodeAndItalicStyling() {
        val raw = "An *italic* note\n```kotlin\nval x = 2 * 3 * 4\n```"
        val transformed = CanvasMarkdownVisualTransformation(
            theme = theme,
            cursorIndex = raw.length,
            isVisualMode = true
        ).filter(AnnotatedString(raw))

        assertTrue(transformed.text.text.startsWith("An italic note\n"))
        assertTrue(transformed.text.text.contains("val x = 2 * 3 * 4"))
        val italicStart = transformed.text.text.indexOf("italic")
        assertTrue(
            transformed.text.spanStyles.any {
                it.start == italicStart && it.end == italicStart + 6 && it.item.fontStyle == FontStyle.Italic
            }
        )
    }

    @Test
    fun sourceModeKeepsVerbatimTextAndHighlightsSyntax() {
        val raw = "## Title\n**bold** `code`"
        val transformed = CanvasMarkdownVisualTransformation(
            theme = theme,
            cursorIndex = 0,
            isVisualMode = false
        ).filter(AnnotatedString(raw))

        assertEquals(raw, transformed.text.text)
        assertTrue(transformed.text.spanStyles.isNotEmpty())
        assertEquals(raw.length, transformed.offsetMapping.originalToTransformed(raw.length))
    }

    @Test
    fun formattingActionsWrapAndPrefixSelectionUsingSharedMarkdownFormatter() {
        val value = TextFieldValue("API Gateway", TextRange(0, 3))
        assertEquals("**API** Gateway", applyCanvasFormatting(value, CanvasFormattingAction.Bold).text)
        assertEquals("*API* Gateway", applyCanvasFormatting(value, CanvasFormattingAction.Italic).text)
        assertEquals("`API` Gateway", applyCanvasFormatting(value, CanvasFormattingAction.InlineCode).text)
        assertEquals("## API Gateway", applyCanvasFormatting(value, CanvasFormattingAction.Heading).text)
        assertEquals("- API Gateway", applyCanvasFormatting(value, CanvasFormattingAction.BulletList).text)
        assertEquals("> API Gateway", applyCanvasFormatting(value, CanvasFormattingAction.Quote).text)
    }

    @Test
    fun smartListContinuationContinuesBulletsNumbersChecklistsAndExitsEmptyLine() {
        // Unordered bullet
        val prevBullet = TextFieldValue("- First item", TextRange(12))
        val nextBullet = TextFieldValue("- First item\n", TextRange(13))
        val continuedBullet = applySmartListContinuation(prevBullet, nextBullet)
        assertEquals("- First item\n- ", continuedBullet.text)
        assertEquals(TextRange(continuedBullet.text.length), continuedBullet.selection)

        // Ordered list
        val prevOrdered = TextFieldValue("1. Step one", TextRange(11))
        val nextOrdered = TextFieldValue("1. Step one\n", TextRange(12))
        val continuedOrdered = applySmartListContinuation(prevOrdered, nextOrdered)
        assertEquals("1. Step one\n2. ", continuedOrdered.text)

        // Checklist
        val prevCheck = TextFieldValue("- [ ] Ship it", TextRange(13))
        val nextCheck = TextFieldValue("- [ ] Ship it\n", TextRange(14))
        val continuedCheck = applySmartListContinuation(prevCheck, nextCheck)
        assertEquals("- [ ] Ship it\n- [ ] ", continuedCheck.text)

        // Exiting empty bullet line
        val prevEmpty = TextFieldValue("- First\n- ", TextRange(10))
        val nextEmpty = TextFieldValue("- First\n- \n", TextRange(11))
        val exited = applySmartListContinuation(prevEmpty, nextEmpty)
        assertEquals("- First\n", exited.text)
        assertFalse(exited.text.endsWith("- "))
    }
}
