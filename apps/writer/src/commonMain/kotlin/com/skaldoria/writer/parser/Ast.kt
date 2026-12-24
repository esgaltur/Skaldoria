package com.skaldoria.writer.parser

/**
 * The AST for the bespoke Skaldoria Writer Markdown Parser.
 * This represents a generic, continuous document, not a presentation deck.
 */
sealed class MarkdownNode

sealed class BlockNode : MarkdownNode()
data class Document(val blocks: List<BlockNode>) : MarkdownNode()

data class Paragraph(val children: List<InlineNode>) : BlockNode()
/**
 * [textStart] is the offset of [text] in the document this heading was parsed from.
 *
 * The outline navigates by it. It has to come from the parser, because the parser is the only
 * thing that knows a `# ...` line inside a fenced code block is not a heading — a caller counting
 * `#` lines itself lands on the wrong one. See `WriterState.navigateToHeading`.
 */
data class Heading(
    val level: Int,
    val text: String,
    val children: List<InlineNode>,
    val textStart: Int = 0
) : BlockNode()
data class CodeBlock(val language: String, val code: String) : BlockNode()
data class ThematicBreak(val raw: String = "---") : BlockNode()
data class MathBlock(val content: String) : BlockNode()
data class Blockquote(val blocks: List<BlockNode>) : BlockNode()
data class BulletList(
    val items: List<String>,
    val isOrdered: Boolean = false,
    /**
     * GFM task state per item, parallel to [items]: null for a plain bullet, false for `[ ]`,
     * true for `[x]`. Empty means every item is plain, so flat lists stay allocation-free.
     */
    val checks: List<Boolean?> = emptyList()
) : BlockNode() {
    init {
        require(checks.isEmpty() || checks.size == items.size) {
            "checks must be parallel to items: ${checks.size} checks for ${items.size} items"
        }
    }

    fun checkOf(index: Int): Boolean? = checks.getOrElse(index) { null }
}

sealed class InlineNode : MarkdownNode()
data class Text(val content: String) : InlineNode()
data class Bold(val children: List<InlineNode>) : InlineNode()
data class Italic(val children: List<InlineNode>) : InlineNode()
data class Code(val content: String) : InlineNode()
data class Strikethrough(val children: List<InlineNode>) : InlineNode()
