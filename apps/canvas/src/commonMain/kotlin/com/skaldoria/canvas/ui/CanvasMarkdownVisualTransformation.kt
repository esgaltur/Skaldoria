package com.skaldoria.canvas.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.skaldoria.markdown.parser.HeadingRules
import com.skaldoria.markdown.parser.MarkdownHighlightTokenizer
import com.skaldoria.markdown.parser.MarkdownTokenKind
import com.skaldoria.theme.PresentationTheme

/**
 * Dual-mode Markdown [VisualTransformation] for Skaldoria Canvas:
 * - **Visual mode (`isVisualMode = true`)**: Whimsical-style inline WYSIWYG editing inside nodes.
 *   Hides heading hashes, inline emphasis markers (`**`, `*`, `_`, `~~`, `` ` ``), and quote markers
 *   unless the caret is actively inside that exact marker/span, while displaying bullets as `•`
 *   and styling headings/emphasis in proportional typography matching card preview mode.
 * - **Source mode (`isVisualMode = false`)**: Syntax-highlighted Markdown source for the optional
 *   Markdown Source Drawer (code blocks, math, Mermaid diagrams, tables).
 *
 * Block grammar comes from the shared [MarkdownHighlightTokenizer] and [HeadingRules] in
 * `:skaldoria-markdown` so Canvas shares one grammar authority with Studio, Writer, and CV.
 */
class CanvasMarkdownVisualTransformation(
    private val theme: PresentationTheme,
    private val cursorIndex: Int,
    private val isVisualMode: Boolean
) : VisualTransformation {

    private data class HeadingVisualStyle(
        val markerLength: Int,
        val fontSize: TextUnit,
        val lineHeight: TextUnit
    )

    private fun headingTypography(level: Int): Pair<TextUnit, TextUnit> = when (level) {
        1 -> 15.sp to 20.sp
        2 -> 14.sp to 18.sp
        else -> 13.sp to 17.sp
    }

    private fun headingStyle(lineWithoutIndent: String): HeadingVisualStyle? {
        val heading = HeadingRules.heading(lineWithoutIndent) ?: return null
        val whitespaceLength = lineWithoutIndent
            .drop(heading.level)
            .takeWhile(Char::isWhitespace)
            .length
        val (fontSize, lineHeight) = headingTypography(heading.level)
        return HeadingVisualStyle(
            markerLength = heading.level + whitespaceLength,
            fontSize = fontSize,
            lineHeight = lineHeight
        )
    }

    private fun AnnotatedString.Builder.styleHeading(
        start: Int,
        end: Int,
        fontSize: TextUnit,
        lineHeight: TextUnit
    ) {
        if (start >= end) return
        addStyle(
            SpanStyle(
                color = theme.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize
            ),
            start,
            end
        )
        addStyle(ParagraphStyle(lineHeight = lineHeight), start, end)
    }

    private fun highlightSource(originalText: String): AnnotatedString {
        val builder = AnnotatedString.Builder(originalText)
        for (token in MarkdownHighlightTokenizer.tokenize(originalText)) {
            when (token.kind) {
                MarkdownTokenKind.Heading -> {
                    val (fontSize, lineHeight) = headingTypography(token.level)
                    builder.addStyle(
                        SpanStyle(color = theme.primary, fontWeight = FontWeight.Bold, fontSize = fontSize),
                        token.start,
                        token.end
                    )
                    builder.addStyle(ParagraphStyle(lineHeight = lineHeight), token.start, token.end)
                }
                MarkdownTokenKind.Bold -> builder.addStyle(
                    SpanStyle(color = theme.textPrimary, fontWeight = FontWeight.Bold),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.InlineCode -> builder.addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = theme.accent,
                        background = theme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.Blockquote -> builder.addStyle(
                    SpanStyle(color = theme.textSecondary, fontStyle = FontStyle.Italic),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.BulletMarker -> builder.addStyle(
                    SpanStyle(color = theme.primary, fontWeight = FontWeight.Bold),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.Strikethrough -> builder.addStyle(
                    SpanStyle(textDecoration = TextDecoration.LineThrough, color = theme.textMuted),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.FenceMarker -> builder.addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, color = theme.textMuted),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.CodeText -> builder.addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = theme.textPrimary,
                        background = theme.surfaceVariant.copy(alpha = 0.35f)
                    ),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.MathBlock, MarkdownTokenKind.Directive -> builder.addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, color = theme.accent),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.TableRow -> builder.addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, color = theme.textSecondary),
                    token.start,
                    token.end
                )
                MarkdownTokenKind.ThematicBreak -> builder.addStyle(
                    SpanStyle(color = theme.textMuted),
                    token.start,
                    token.end
                )
                else -> Unit
            }
        }
        return builder.toAnnotatedString()
    }

    override fun filter(text: AnnotatedString): TransformedText {
        val originalText = text.text
        if (originalText.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        if (!isVisualMode) return TransformedText(highlightSource(originalText), OffsetMapping.Identity)

        val builder = AnnotatedString.Builder()
        val origToTrans = IntArray(originalText.length + 1)
        val transToOrigList = mutableListOf<Int>()

        var origIdx = 0
        var transIdx = 0

        fun appendVisible(str: String, shown: String = str) {
            require(shown.length == str.length) { "1:1 substitution required for exact offset mapping" }
            for (i in str.indices) {
                origToTrans[origIdx] = transIdx
                transToOrigList.add(origIdx)
                origIdx++
                transIdx++
            }
            builder.append(shown)
        }

        fun appendHidden(count: Int) {
            repeat(count) {
                origToTrans[origIdx] = transIdx
                origIdx++
            }
        }

        fun inlineStyleFor(marker: String): SpanStyle = when (marker) {
            "**" -> SpanStyle(fontWeight = FontWeight.Bold, color = theme.textPrimary)
            "~~" -> SpanStyle(textDecoration = TextDecoration.LineThrough, color = theme.textMuted)
            "`" -> SpanStyle(
                fontFamily = FontFamily.Monospace,
                color = theme.accent,
                background = theme.surfaceVariant.copy(alpha = 0.55f)
            )
            else -> SpanStyle(fontStyle = FontStyle.Italic, color = theme.textPrimary)
        }

        /**
         * Folds inline Markdown delimiters (`**`, `*`, `_`, `~~`, `` ` ``) across `[origIdx, lineEnd)`.
         * When the caret sits strictly inside an inline span, its delimiters stay softly visible so
         * the user can edit them without guesswork; everywhere else on the line, delimiters vanish
         * so typing feels like a native Whimsical text box.
         */
        fun appendFoldedInline(lineEnd: Int) {
            while (origIdx < lineEnd) {
                val marker = when {
                    originalText.startsWith("**", origIdx) -> "**"
                    originalText.startsWith("~~", origIdx) -> "~~"
                    originalText[origIdx] == '`' -> "`"
                    originalText[origIdx] == '*' || originalText[origIdx] == '_' ->
                        originalText[origIdx].toString()
                    else -> null
                }
                val closingIndex = marker?.let {
                    originalText.indexOf(it, origIdx + it.length)
                        .takeIf { close -> close in (origIdx + it.length) until lineEnd }
                }

                if (marker == null || closingIndex == null) {
                    appendVisible(originalText[origIdx].toString())
                    continue
                }

                val spanStart = origIdx
                val spanEnd = closingIndex + marker.length
                val caretInsideSpan = cursorIndex in (spanStart + 1) until spanEnd
                val style = inlineStyleFor(marker)

                if (caretInsideSpan) {
                    val openStart = transIdx
                    appendVisible(marker)
                    builder.addStyle(SpanStyle(color = theme.textMuted.copy(alpha = 0.55f)), openStart, transIdx)

                    val contentStart = transIdx
                    appendVisible(originalText.substring(origIdx, closingIndex))
                    builder.addStyle(style, contentStart, transIdx)

                    val closeStart = transIdx
                    appendVisible(marker)
                    builder.addStyle(SpanStyle(color = theme.textMuted.copy(alpha = 0.55f)), closeStart, transIdx)
                } else {
                    appendHidden(marker.length)
                    val contentStart = transIdx
                    appendVisible(originalText.substring(origIdx, closingIndex))
                    builder.addStyle(style, contentStart, transIdx)
                    appendHidden(marker.length)
                }
            }
        }

        val lineBlocks = HashMap<Int, MarkdownTokenKind>()
        val bulletMarkerEnds = HashMap<Int, Int>()
        for (token in MarkdownHighlightTokenizer.tokenize(originalText)) {
            when (token.kind) {
                in VERBATIM_LINES, MarkdownTokenKind.ThematicBreak, MarkdownTokenKind.Blockquote ->
                    lineBlocks.getOrPut(token.start) { token.kind }
                MarkdownTokenKind.BulletMarker -> bulletMarkerEnds[token.start] = token.end
                else -> Unit
            }
        }

        fun styleVerbatim(kind: MarkdownTokenKind, start: Int, end: Int) {
            if (start >= end) return
            when (kind) {
                MarkdownTokenKind.FenceMarker -> builder.addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, color = theme.textMuted.copy(alpha = 0.7f)),
                    start,
                    end
                )
                MarkdownTokenKind.CodeText -> builder.addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = theme.textPrimary,
                        background = theme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    start,
                    end
                )
                MarkdownTokenKind.MathBlock, MarkdownTokenKind.Directive -> builder.addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, color = theme.accent),
                    start,
                    end
                )
                else -> Unit
            }
        }

        val lines = originalText.split('\n')
        var lineStart = 0

        for (line in lines) {
            val lineEnd = lineStart + line.length
            val trimmedLine = line.trimStart()
            val indentationLength = line.length - trimmedLine.length
            val heading = headingStyle(trimmedLine)
            val block = lineBlocks[lineStart]
            val bulletEnd = bulletMarkerEnds[lineStart]

            when {
                heading == null && block != null && block in VERBATIM_LINES -> {
                    val start = transIdx
                    appendVisible(line)
                    styleVerbatim(block, start, transIdx)
                }

                heading == null && block == MarkdownTokenKind.ThematicBreak -> {
                    val start = transIdx
                    val caretOnLine = cursorIndex in lineStart..lineEnd
                    if (caretOnLine) {
                        appendVisible(line)
                    } else {
                        appendVisible(line, RULE_CHAR.toString().repeat(line.length))
                    }
                    builder.addStyle(SpanStyle(color = theme.textMuted.copy(alpha = 0.55f)), start, transIdx)
                }

                heading == null && block == MarkdownTokenKind.Blockquote -> {
                    val markerLen = if (trimmedLine.startsWith("> ")) 2 else 1
                    val markerStart = lineStart + indentationLength
                    val editingMarker = cursorIndex in (markerStart + 1) until (markerStart + markerLen)
                    if (indentationLength > 0) appendVisible(line.take(indentationLength))
                    if (editingMarker) {
                        val mStart = transIdx
                        appendVisible(originalText.substring(origIdx, origIdx + markerLen))
                        builder.addStyle(SpanStyle(color = theme.textMuted.copy(alpha = 0.6f)), mStart, transIdx)
                    } else {
                        appendHidden(markerLen)
                    }
                    val start = transIdx
                    appendFoldedInline(lineEnd)
                    builder.addStyle(
                        SpanStyle(color = theme.textSecondary, fontStyle = FontStyle.Italic),
                        start,
                        transIdx
                    )
                }

                heading == null && bulletEnd != null -> {
                    val marker = originalText.substring(lineStart, bulletEnd)
                    val start = transIdx
                    appendVisible(marker, marker.replaceFirst(UNORDERED_MARKER, BULLET_CHAR.toString()))
                    builder.addStyle(
                        SpanStyle(color = theme.primary, fontWeight = FontWeight.Bold),
                        start,
                        transIdx
                    )
                    appendFoldedInline(lineEnd)
                }

                else -> {
                    if (indentationLength > 0) {
                        appendVisible(line.take(indentationLength))
                    }
                    val markerStart = lineStart + indentationLength
                    val editingHeadingMarker = heading != null &&
                        cursorIndex in (markerStart + 1) until (markerStart + heading.markerLength)
                    val contentStart = transIdx
                    if (heading != null) {
                        if (editingHeadingMarker) {
                            val mStart = transIdx
                            appendVisible(originalText.substring(origIdx, origIdx + heading.markerLength))
                            builder.addStyle(SpanStyle(color = theme.textMuted.copy(alpha = 0.6f)), mStart, transIdx)
                        } else {
                            appendHidden(heading.markerLength)
                        }
                    }
                    appendFoldedInline(lineEnd)
                    if (heading != null) {
                        builder.styleHeading(contentStart, transIdx, heading.fontSize, heading.lineHeight)
                    }
                }
            }

            if (lineEnd < originalText.length) {
                appendVisible("\n")
            }
            lineStart = lineEnd + 1
        }

        origToTrans[origIdx] = transIdx
        transToOrigList.add(origIdx)
        val transToOrig = transToOrigList.toIntArray()

        return TransformedText(
            builder.toAnnotatedString(),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int {
                    if (offset < 0) return 0
                    if (offset > originalText.length) return transIdx
                    return origToTrans[offset]
                }

                override fun transformedToOriginal(offset: Int): Int {
                    if (offset < 0) return 0
                    if (offset >= transToOrig.size) return originalText.length
                    return transToOrig[offset]
                }
            }
        )
    }

    private companion object {
        val VERBATIM_LINES = setOf(
            MarkdownTokenKind.FenceMarker,
            MarkdownTokenKind.CodeText,
            MarkdownTokenKind.MathBlock,
            MarkdownTokenKind.TableRow,
            MarkdownTokenKind.Directive
        )
        const val BULLET_CHAR = '\u2022'
        const val RULE_CHAR = '\u2500'
        val UNORDERED_MARKER = Regex("[-*+]")
    }
}
