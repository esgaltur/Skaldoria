package com.skaldoria.writer

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import com.skaldoria.shared.ui.theme.Themes
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class WriterEditorInteractionTest {

    @Test
    fun editorAcceptsRealComposeTextInput() = runComposeUiTest {
        val state = WriterState("")
        setWriterContent(state)

        onNodeWithTag(WriterTestTags.Editor).performClick()
        onNodeWithTag(WriterTestTags.Editor).performTextInput("Working editor")
        waitForIdle()

        assertEquals("Working editor", state.text)
        assertTrue(state.isDirty)
    }

    @Test
    fun formattingToolbarMutatesSelectedMarkdown() = runComposeUiTest {
        val state = WriterState("bold me")
        state.updateText(TextFieldValue("bold me", TextRange(0, 7)))
        setWriterContent(state)

        onNodeWithTag(WriterTestTags.format(WriterFormat.Bold)).performClick()
        waitForIdle()

        assertEquals("**bold me**", state.text)
    }

    /**
     * One switch picks how the document is shown, and each choice shows it once. The old Split
     * layout put the editor beside a preview of itself, which Visual mode already is.
     */
    @Test
    fun everyModeShowsEitherTheEditorOrThePreviewNeverBoth() = runComposeUiTest {
        val state = WriterState("# Rendered heading\n\nBody")
        setWriterContent(state)

        WriterMode.entries.forEach { mode ->
            onNodeWithTag(WriterTestTags.mode(mode)).performClick()
            waitForIdle()
            assertEquals(mode, state.mode)
            if (mode == WriterMode.Preview) {
                onNodeWithTag(WriterTestTags.Editor).assertDoesNotExist()
                onNodeWithTag(WriterTestTags.Preview).assertIsDisplayed()
            } else {
                onNodeWithTag(WriterTestTags.Editor).assertIsDisplayed()
                onNodeWithTag(WriterTestTags.Preview).assertDoesNotExist()
            }
        }
    }

    /** Visual and Source are two renderings of one editor: switching keeps the text and caret. */
    @Test
    fun switchingBetweenVisualAndSourceKeepsTextAndSelection() = runComposeUiTest {
        val state = WriterState("# Title\n\nBody")
        state.updateText(TextFieldValue("# Title\n\nBody", TextRange(9, 13)))
        setWriterContent(state)

        onNodeWithTag(WriterTestTags.mode(WriterMode.Source)).performClick()
        waitForIdle()
        onNodeWithTag(WriterTestTags.mode(WriterMode.Visual)).performClick()
        waitForIdle()

        assertEquals("# Title\n\nBody", state.text)
        assertEquals(TextRange(9, 13), state.textValue.selection)
    }

    @Test
    fun clickingOutlineHeadingMovesSelectionIntoSource() = runComposeUiTest {
        val state = WriterState("# First\n\n## Target heading\n\nBody")
        setWriterContent(state)

        onNodeWithTag(WriterTestTags.heading(1)).performClick()
        waitForIdle()

        assertEquals(
            "Target heading",
            state.textValue.annotatedString.subSequence(
                state.textValue.selection.start,
                state.textValue.selection.end
            ).text
        )
    }

    @Test
    fun focusModeKeepsEditorAvailableAndRemovesApplicationChrome() = runComposeUiTest {
        val state = WriterState("Focus")
        setWriterContent(state)

        onNodeWithTag(WriterTestTags.FocusToggle).performClick()
        waitForIdle()

        assertTrue(state.isFocusMode)
        onNodeWithTag(WriterTestTags.Editor).assertIsDisplayed()
        onNodeWithTag(WriterTestTags.Outline).assertDoesNotExist()
        onNodeWithTag(WriterTestTags.mode(WriterMode.Visual)).assertDoesNotExist()
    }

    /**
     * Focus mode used to hide the control that turned it on, leaving Esc and F11 as the only exits
     * and nothing on screen to say so.
     */
    @Test
    fun focusModeOffersAVisibleWayOut() = runComposeUiTest {
        val state = WriterState("Focus")
        setWriterContent(state)

        onNodeWithTag(WriterTestTags.FocusExit).assertDoesNotExist()

        onNodeWithTag(WriterTestTags.FocusToggle).performClick()
        waitForIdle()
        assertTrue(state.isFocusMode)

        onNodeWithTag(WriterTestTags.FocusExit).assertIsDisplayed()
        onNodeWithTag(WriterTestTags.FocusExit).performClick()
        waitForIdle()

        assertFalse(state.isFocusMode, "the exit chip must leave focus mode")
        onNodeWithTag(WriterTestTags.mode(WriterMode.Visual)).assertIsDisplayed()
    }

    /** Formatting edits the source, so Preview, which can't be edited, has no formatting row. */
    @Test
    fun previewHidesFormattingButKeepsTheModeSwitch() = runComposeUiTest {
        val state = WriterState("# Title\n\nBody")
        setWriterContent(state)

        onNodeWithTag(WriterTestTags.format(WriterFormat.Bold)).assertIsDisplayed()

        onNodeWithTag(WriterTestTags.mode(WriterMode.Preview)).performClick()
        waitForIdle()

        onNodeWithTag(WriterTestTags.format(WriterFormat.Bold)).assertDoesNotExist()
        WriterMode.entries.forEach { onNodeWithTag(WriterTestTags.mode(it)).assertIsDisplayed() }
    }

    @Test
    fun themeCanBePickedDirectlyRatherThanCycled() {
        val state = WriterState("x")
        val first = state.theme.name

        state.selectTheme(Themes.all.lastIndex)
        assertEquals(Themes.all.last().name, state.theme.name)

        state.selectTheme(0)
        assertEquals(Themes.all.first().name, state.theme.name)
        assertEquals(first, state.theme.name, "index 0 is where the writer starts")

        // Out-of-range selections are ignored rather than crashing the toolbar.
        state.selectTheme(-1)
        state.selectTheme(Themes.all.size)
        assertEquals(Themes.all.first().name, state.theme.name)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.setWriterContent(state: WriterState) {
        setContent { WriterEditor(state = state) }
        waitForIdle()
        onNodeWithTag(WriterTestTags.Root).assertIsDisplayed()
    }
}
