package com.skaldoria.writer.parser

import com.skaldoria.markdown.parser.EmphasisRules
import com.skaldoria.markdown.parser.FenceRules
import com.skaldoria.markdown.parser.HeadingRules
import com.skaldoria.markdown.parser.ListRules
import com.skaldoria.markdown.parser.MathRules
import com.skaldoria.markdown.parser.ThematicBreakRules

/**
 * A bespoke Document Parser engineered for Skaldoria Writer.
 * 
 * Adheres to SOLID principles:
 * - Single Responsibility: It builds a generic Document AST from lines of text.
 * - Open/Closed: Reuses shared syntax matchers (FenceRules, HeadingRules) without modifying them.
 * - Dependency Inversion: Defers syntax definition to the shared `:skaldoria-markdown` rules.
 */
class DocumentParser {

    fun parse(markdown: String): Document {
        val lines = markdown.lines()
        val lineStarts = lineStartOffsets(markdown, lines.size)
        val blocks = mutableListOf<BlockNode>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            
            // 1. Thematic Break
            if (ThematicBreakRules.isThematicBreak(line)) {
                blocks.add(ThematicBreak(trimmed))
                i++
                continue
            }
            
            // 2. Heading
            val headingInfo = HeadingRules.heading(line)
            if (headingInfo != null) {
                blocks.add(
                    Heading(
                        level = headingInfo.level,
                        text = headingInfo.text,
                        children = parseInline(headingInfo.text),
                        textStart = lineStarts[i] + headingInfo.textStart
                    )
                )
                i++
                continue
            }
            
            // 3. Code Blocks
            val fenceOpening = FenceRules.openingFence(trimmed)
            if (fenceOpening != null) {
                val language = fenceOpening.language
                val codeContent = StringBuilder()
                i++
                while (i < lines.size) {
                    val currentTrimmed = lines[i].trim()
                    if (FenceRules.closes(currentTrimmed, fenceOpening)) {
                        i++ // skip closing fence
                        break
                    }
                    codeContent.append(lines[i]).append("\n")
                    i++
                }
                blocks.add(CodeBlock(language, codeContent.toString().removeSuffix("\n")))
                continue
            }

            // 4. Math Blocks
            if (MathRules.opensBlock(line)) {
                val mathContent = StringBuilder()
                i++
                while (i < lines.size) {
                    val currentTrimmed = lines[i].trim()
                    if (MathRules.closesBlock(currentTrimmed)) {
                        i++ // skip closing $$
                        break
                    }
                    mathContent.append(lines[i]).append("\n")
                    i++
                }
                blocks.add(MathBlock(mathContent.toString().removeSuffix("\n")))
                continue
            }
            
            // 5. Single-line Math
            if (MathRules.isSingleLine(line)) {
                // Strip $$
                val content = trimmed.removeSurrounding("$$").trim()
                blocks.add(MathBlock(content))
                i++
                continue
            }
            
            // 6. Blockquotes
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size) {
                    val currentTrimmed = lines[i].trim()
                    if (!currentTrimmed.startsWith(">")) break
                    quoteLines.add(currentTrimmed.removePrefix(">").trim())
                    i++
                }
                val innerDoc = parse(quoteLines.joinToString("\n"))
                blocks.add(Blockquote(innerDoc.blocks))
                continue
            }

            // 7. Lists (bullet and ordered), through the shared grammar so task markers parse
            //    exactly as they do in the deck and canvas. A change of marker kind starts a new
            //    list, matching the deck.
            val firstItem = ListRules.listItem(line)
            if (firstItem != null) {
                val items = mutableListOf<String>()
                val checks = mutableListOf<Boolean?>()
                val isOrdered = firstItem.isOrdered
                while (i < lines.size) {
                    val item = ListRules.listItem(lines[i]) ?: break
                    if (item.isOrdered != isOrdered) break
                    items.add(item.content)
                    checks.add(item.checked)
                    i++
                }
                blocks.add(
                    BulletList(
                        items = items,
                        isOrdered = isOrdered,
                        checks = if (checks.all { it == null }) emptyList() else checks
                    )
                )
                continue
            }
            
            // 8. Blank lines
            if (trimmed.isEmpty()) {
                i++
                continue
            }
            
            // 7. Paragraphs
            val paraText = StringBuilder()
            while (i < lines.size) {
                val currentLine = lines[i]
                val currentTrimmed = currentLine.trim()
                
                // Break paragraph on new block elements
                if (currentTrimmed.isEmpty() || 
                    ThematicBreakRules.isThematicBreak(currentLine) || 
                    HeadingRules.heading(currentLine) != null || 
                    FenceRules.openingFence(currentTrimmed) != null ||
                    MathRules.opensBlock(currentLine) ||
                    MathRules.isSingleLine(currentLine) ||
                    currentTrimmed.startsWith(">") ||
                    Regex("""^[-*+]\s+(.+)$""").matches(currentTrimmed) ||
                    Regex("""^\d+\.\s+(.+)$""").matches(currentTrimmed)
                ) {
                    break
                }
                
                paraText.append(currentLine).append("\n")
                i++
            }
            blocks.add(Paragraph(parseInline(paraText.toString().trimEnd())))
        }
        
        return Document(blocks)
    }
    
    private fun parseInline(text: String): List<InlineNode> {
        val nodes = mutableListOf<InlineNode>()
        val buffer = StringBuilder()
        var i = 0

        fun flushBuffer() {
            if (buffer.isNotEmpty()) {
                nodes.add(Text(buffer.toString()))
                buffer.clear()
            }
        }

        while (i < text.length) {
            val c = text[i]

            // Inline code: `...`
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    flushBuffer()
                    nodes.add(Code(text.substring(i + 1, end)))
                    i = end + 1
                    continue
                }
            }

            // Strikethrough: ~~...~~
            if (c == '~' && i + 1 < text.length && text[i + 1] == '~') {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flushBuffer()
                    nodes.add(Strikethrough(parseInline(text.substring(i + 2, end))))
                    i = end + 2
                    continue
                }
            }

            // Bold (** / __) and italic (* / _), delimited by the shared flanking rules.
            val emphasis = EmphasisRules.match(text, i)
            if (emphasis != null) {
                flushBuffer()
                val content = parseInline(text.substring(emphasis.contentStart, emphasis.contentEnd))
                nodes.add(if (emphasis.strong) Bold(content) else Italic(content))
                i = emphasis.end
                continue
            }

            buffer.append(c)
            i++
        }

        flushBuffer()
        return nodes
    }

    /**
     * The character offset at which each line of [markdown] begins.
     *
     * Derived by walking the real separators rather than summing `line.length + 1`, because
     * `lines()` strips a `\r\n` down to the text and the naive sum then drifts by one character
     * per preceding line — on Windows, where most of this project's documents are written, that
     * would put every heading offset past the first line in the wrong place.
     */
    private fun lineStartOffsets(markdown: String, lineCount: Int): IntArray {
        val starts = IntArray(lineCount)
        var index = 0
        for (line in 0 until lineCount) {
            starts[line] = index
            val nextBreak = markdown.indexOf('\n', index)
            index = if (nextBreak < 0) markdown.length else nextBreak + 1
        }
        return starts
    }
}
