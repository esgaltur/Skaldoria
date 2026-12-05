package com.skaldoria.writer

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.skaldoria.writer.parser.DocumentParser
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WriterStateTest {

    @Test
    fun editingAndSavingTracksDirtyState() {
        val state = WriterState("hello")
        val store = InMemoryWriterStore()
        val controller = WriterFileController(store)

        state.updateText(TextFieldValue("hello world"))
        assertTrue(state.isDirty)

        assertTrue(controller.save(state, File("notes")))
        assertEquals("hello world", store.files["notes.md"])
        assertEquals("notes.md", state.currentFile?.name)
        assertFalse(state.isDirty)
    }

    @Test
    fun openingDocumentUpdatesTextAstAndCurrentFile() {
        val store = InMemoryWriterStore(mutableMapOf("opened.md" to "# Opened\n\nBody"))
        val state = WriterState("")

        assertTrue(WriterFileController(store).open(state, File("opened.md")))
        assertEquals("# Opened\n\nBody", state.text)
        assertEquals("Opened", state.headings.single().text)
        assertFalse(state.isDirty)
    }

    @Test
    fun failedFileOperationIsReportedWithoutDestroyingDocument() {
        val state = WriterState("keep me")
        val failingStore = object : WriterDocumentStore {
            override fun read(file: File): String = error("disk unavailable")
            override fun write(file: File, content: String) = error("disk unavailable")
        }

        assertFalse(WriterFileController(failingStore).open(state, File("missing.md")))
        assertEquals("keep me", state.text)
        assertTrue(state.errorMessage.orEmpty().contains("disk unavailable"))
    }

    /** The outline selects source text, so from Preview it returns to the editor last used. */
    @Test
    fun outlineNavigationSelectsHeadingSourceAndReturnsToTheEditorLastUsed() {
        val markdown = "# First\n\nParagraph\n\n## Second heading\n\nEnd"
        val state = WriterState(markdown)
        state.selectMode(WriterMode.Source)
        state.selectMode(WriterMode.Preview)

        assertTrue(state.navigateToHeading(1))
        assertEquals(WriterMode.Source, state.mode)
        assertEquals(
            "Second heading",
            state.textValue.annotatedString.subSequence(
                state.textValue.selection.start,
                state.textValue.selection.end
            ).text
        )
    }

    @Test
    fun previewDisablesFocusMode() {
        val state = WriterState("")
        state.updateFocusMode(true)
        assertTrue(state.isFocusMode)

        state.selectMode(WriterMode.Preview)

        assertFalse(state.isFocusMode)
        state.updateFocusMode(true)
        assertFalse(state.isFocusMode)
    }

    @Test
    fun formattingOperatesOnCurrentSelection() {
        val state = WriterState("important")
        state.updateText(TextFieldValue("important", TextRange(0, 9)))

        state.applyFormat(WriterFormat.Bold)

        assertEquals("**important**", state.text)
    }

    @Test
    fun staleBackgroundParseResultIsIgnored() {
        val state = WriterState("# Current")
        state.updateText(TextFieldValue("# New"))

        state.acceptParsedDocument("# Current", DocumentParser().parse("# Stale"))

        assertEquals("Current", state.headings.single().text)
    }

    /**
     * The outline used to re-scan the source for `#` lines and count them. The parser does not
     * treat a `#` inside a fenced code block as a heading, so the two disagreed from the first
     * fence onwards: asking for "Second heading" selected the Python comment instead.
     */
    @Test
    fun outlineNavigationIgnoresHeadingLookalikesInsideCodeFences() {
        val markdown = buildString {
            appendLine("# First")
            appendLine()
            appendLine("```python")
            appendLine("# not a heading, just a comment")
            appendLine("# nor is this one")
            appendLine("```")
            appendLine()
            append("## Second heading")
        }
        val state = WriterState(markdown)

        assertEquals(listOf("First", "Second heading"), state.headings.map { it.text })
        assertTrue(state.navigateToHeading(1))
        assertEquals("Second heading", state.selectedText())
    }

    @Test
    fun outlineNavigationSelectsIndentedAndRepeatedHeadings() {
        val state = WriterState("# Alpha\n\nAlpha appears in prose too.\n\n   ### Alpha\n")

        assertTrue(state.navigateToHeading(1))
        assertEquals("Alpha", state.selectedText())
        // The second Alpha, not the first: offset 33 is the indented heading's text.
        assertTrue(state.textValue.selection.start > 30, state.textValue.selection.toString())
    }

    @Test
    fun outlineNavigationSurvivesAStaleParsedDocument() {
        val state = WriterState("# A heading long enough to overrun\n\nbody")
        // The parsed document still describes the old, longer text.
        state.updateText(TextFieldValue("#"))

        assertTrue(state.navigateToHeading(0))
        assertTrue(state.textValue.selection.end <= state.text.length)
    }

    @Test
    fun savingPublishesThroughTheAtomicWriter() {
        val target = File.createTempFile("writer_save_", ".md")
        target.writeText("the original")
        try {
            val state = WriterState("replacement")

            assertTrue(WriterFileController().save(state, target))
            assertEquals("replacement", target.readText())
            val leftovers = target.parentFile.listFiles().orEmpty()
                .filter { it.name.startsWith(".${target.name}") && it.name.endsWith(".tmp") }
            assertTrue(leftovers.isEmpty(), "temporary files left behind: ${leftovers.map { it.name }}")
        } finally {
            target.delete()
        }
    }

    private fun WriterState.selectedText(): String =
        text.substring(textValue.selection.start, textValue.selection.end)

    private class InMemoryWriterStore(
        val files: MutableMap<String, String> = mutableMapOf()
    ) : WriterDocumentStore {
        override fun read(file: File): String = files.getValue(file.name)
        override fun write(file: File, content: String) {
            files[file.name] = content
        }
    }
}
