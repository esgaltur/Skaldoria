package com.skaldoria.writer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.skaldoria.shared.ui.formatting.MarkdownFormatter
import com.skaldoria.shared.ui.theme.Themes
import com.skaldoria.writer.parser.Document
import com.skaldoria.writer.parser.DocumentParser
import com.skaldoria.writer.parser.Heading
import com.skaldoria.platform.*
import com.skaldoria.platform.LocalFile as File

/**
 * How the Writer shows the document. One choice, so the document is on screen once: the old
 * `Edit | Split | Preview` layouts and `Visual | Source` renderings made six combinations, and
 * Split put the editor beside a preview of itself, which Visual mode already is.
 */
enum class WriterMode(val tooltip: String) {
    /** Markdown takes shape as you type; its marks show only where the caret is. */
    Visual("Visual — Markdown takes shape as you type"),

    /** Every Markdown character, highlighted. */
    Source("Source — every Markdown character, highlighted"),

    /** The finished document, read-only. The only mode that draws diagrams, formulas and code. */
    Preview("Preview — the finished document, with diagrams and formulas");

    val isEditing: Boolean get() = this != Preview
}

enum class WriterFormat { Bold, Italic, Strikethrough, Code, Heading1, Heading2, Quote, List, Checklist }

/** Owns the writer's document and UI state independently from Compose rendering. */
class WriterState(
    initialText: String = STARTER_MARKDOWN,
    private val parser: DocumentParser = DocumentParser()
) {
    var textValue by mutableStateOf(TextFieldValue(initialText))
        private set

    var document by mutableStateOf(parser.parse(initialText))
        private set

    var currentFile by mutableStateOf<File?>(null)
        private set

    var mode by mutableStateOf(WriterMode.Visual)
        private set

    /** Where the outline returns to from Preview, since it selects source text. */
    private var lastEditingMode = WriterMode.Visual

    var isFocusMode by mutableStateOf(false)
        private set

    var isSidebarOpen by mutableStateOf(true)
        private set

    var currentThemeIndex by mutableStateOf(0)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var savedText by mutableStateOf(initialText)

    val text: String get() = textValue.text
    val theme get() = Themes.all[currentThemeIndex]
    val headings: List<Heading> get() = document.blocks.filterIsInstance<Heading>()
    val isDirty: Boolean get() = text != savedText
    val wordCount: Int get() = WORD_PATTERN.findAll(text).count()
    val readTimeMinutes: Int get() = maxOf(1, wordCount / WORDS_PER_MINUTE)

    fun updateText(value: TextFieldValue) {
        textValue = value
    }

    fun acceptParsedDocument(sourceText: String, parsedDocument: Document) {
        if (sourceText == text) document = parsedDocument
    }

    fun load(file: File, content: String) {
        currentFile = file
        savedText = content
        textValue = TextFieldValue(content)
        document = parser.parse(content)
        errorMessage = null
    }

    fun markSaved(file: File) {
        currentFile = file
        savedText = text
        errorMessage = null
    }

    fun reportError(message: String) {
        errorMessage = message
    }

    fun clearError() {
        errorMessage = null
    }

    fun selectMode(selected: WriterMode) {
        mode = selected
        if (selected.isEditing) lastEditingMode = selected else isFocusMode = false
    }

    fun toggleSidebar() {
        isSidebarOpen = !isSidebarOpen
    }

    fun updateFocusMode(enabled: Boolean) {
        if (mode.isEditing) isFocusMode = enabled
    }

    fun toggleFocusMode() {
        updateFocusMode(!isFocusMode)
    }

    /** Pick a theme directly. [cycleTheme] remains for the keyboard path. */
    fun selectTheme(index: Int) {
        if (index in Themes.all.indices) currentThemeIndex = index
    }

    fun cycleTheme() {
        currentThemeIndex = (currentThemeIndex + 1) % Themes.all.size
    }

    fun applyFormat(format: WriterFormat) {
        textValue = when (format) {
            WriterFormat.Bold -> MarkdownFormatter.toggleBold(textValue)
            WriterFormat.Italic -> MarkdownFormatter.toggleItalic(textValue)
            WriterFormat.Strikethrough -> MarkdownFormatter.toggleStrikethrough(textValue)
            WriterFormat.Code -> MarkdownFormatter.toggleCode(textValue)
            WriterFormat.Heading1 -> MarkdownFormatter.toggleHeader1(textValue)
            WriterFormat.Heading2 -> MarkdownFormatter.toggleHeader2(textValue)
            WriterFormat.Quote -> MarkdownFormatter.toggleQuote(textValue)
            WriterFormat.List -> MarkdownFormatter.toggleList(textValue)
            WriterFormat.Checklist -> MarkdownFormatter.toggleChecklist(textValue)
        }
    }

    /**
     * Selects the source text of the outline entry at [headingIndex].
     *
     * The offset comes from the parsed document, not from re-scanning [text] for `#` lines. The
     * re-scan counted every heading-shaped line, including the ones the parser had already
     * decided were *not* headings — a `# comment` inside a fenced code block, most commonly — so
     * the outline and the caret disagreed from the first fence onwards and every entry after it
     * jumped to the wrong place.
     *
     * The parsed document can lag [text] by a keystroke (see [acceptParsedDocument]), so the
     * range is clamped: a stale offset must move the caret to a defensible place, never throw.
     */
    fun navigateToHeading(headingIndex: Int): Boolean {
        val heading = headings.getOrNull(headingIndex) ?: return false

        val start = heading.textStart.coerceIn(0, text.length)
        val end = (start + heading.text.length).coerceAtMost(text.length)
        textValue = textValue.copy(selection = TextRange(start, end))
        if (!mode.isEditing) mode = lastEditingMode
        return true
    }

    companion object {
        const val STARTER_MARKDOWN = """# Welcome to Skaldoria Writer

Write in **Visual** mode and Markdown takes shape as you type. **Source** shows every Markdown character, and **Preview** shows the finished document, with diagrams and formulas.

## Start here

Select text and use the formatting toolbar, or press Ctrl+B / Ctrl+I."""

        private val WORD_PATTERN = Regex("""\S+""")
        private const val WORDS_PER_MINUTE = 200
    }
}
