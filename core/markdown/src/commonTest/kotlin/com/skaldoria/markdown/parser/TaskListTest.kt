package com.skaldoria.markdown.parser

import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.markdown.models.SlideLayoutType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * GFM task lists: `- [ ]` / `- [x]` parse as [SlideElement.TaskList], render as checkboxes,
 * and toggle back into the source. Before this, a task item was a plain bullet whose text
 * still carried its literal `[ ]` marker — every renderer showed `• [ ] task`.
 */
class TaskListTest {

    private fun elements(markdown: String): List<SlideElement> =
        MarkdownSlideParser.parse(markdown).single().elements

    @Test
    fun `task markers parse into a task list with check states`() {
        val list = assertIs<SlideElement.TaskList>(
            elements("# Plan\n\n- [ ] Ship it\n- [x] Write tests\n- [X] Review").single()
        )
        assertEquals(listOf("Ship it", "Write tests", "Review"), list.items.map { it.text })
        assertEquals(listOf(false, true, true), list.items.map { it.checked })
    }

    @Test
    fun `a plain list stays a bullet list`() {
        val list = assertIs<SlideElement.BulletList>(elements("- One\n- Two").single())
        assertEquals(listOf("One", "Two"), list.items)
        assertTrue(list.depths.isEmpty(), "a flat list carries no depth table")
    }

    @Test
    fun `a mixed list is one task list with plain items kept plain`() {
        val list = assertIs<SlideElement.TaskList>(elements("- [ ] Task\n- Plain").single())
        assertEquals(false, list.items[0].checked)
        assertNull(list.items[1].checked, "a plain item in a task list carries no check state")
        assertEquals("Plain", list.items[1].text)
    }

    @Test
    fun `every bullet marker and ordered markers accept tasks`() {
        assertIs<SlideElement.TaskList>(elements("* [ ] Star").single())
        assertIs<SlideElement.TaskList>(elements("+ [x] Plus").single())
        val ordered = assertIs<SlideElement.TaskList>(elements("1. [x] First\n2. [ ] Second").single())
        assertEquals(listOf(true, false), ordered.items.map { it.checked })
    }

    @Test
    fun `GFM strictness — a marker without following space is prose`() {
        val noSpace = assertIs<SlideElement.BulletList>(elements("- [x]done").single())
        assertEquals("[x]done", noSpace.items.single())
        val notACheck = assertIs<SlideElement.BulletList>(elements("- [foo] bar").single())
        assertEquals("[foo] bar", notACheck.items.single())
    }

    @Test
    fun `an empty task is still a task`() {
        val list = assertIs<SlideElement.TaskList>(elements("- [ ]").single())
        assertEquals("", list.items.single().text)
        assertEquals(false, list.items.single().checked)
    }

    @Test
    fun `indentation nests both bullet and task lists`() {
        val bullets = assertIs<SlideElement.BulletList>(
            elements("- Parent\n  - Child\n    - Grandchild\n- Sibling").single()
        )
        assertEquals(listOf(0, 1, 2, 0), bullets.depths)

        val tasks = assertIs<SlideElement.TaskList>(
            elements("- [ ] Parent\n  - [x] Child\n\t- [ ] Tabbed").single()
        )
        assertEquals(listOf(0, 1, 1), tasks.items.map { it.depth })
    }

    @Test
    fun `a task list classifies as a bullet layout`() {
        val slide = MarkdownSlideParser.parse("# Plan\n\n- [ ] One\n- [x] Two").single()
        assertEquals(SlideLayoutType.BULLET_LIST, slide.layoutType)
    }

    // ---- toggling back into the source ----

    @Test
    fun `toggle flips the nth task and preserves everything else`() {
        val source = "# Plan\n\n- [ ] First\n- [x] Second\n  - [ ] Nested"
        val once = MarkdownSlideParser.toggleTaskListItem(source, 0)
        assertEquals("# Plan\n\n- [x] First\n- [x] Second\n  - [ ] Nested", once)
        val twice = MarkdownSlideParser.toggleTaskListItem(once, 2)
        assertEquals("# Plan\n\n- [x] First\n- [x] Second\n  - [x] Nested", twice)
        val back = MarkdownSlideParser.toggleTaskListItem(twice, 1)
        assertEquals("# Plan\n\n- [x] First\n- [ ] Second\n  - [x] Nested", back)
    }

    @Test
    fun `toggle counts occurrences, so duplicate wording stays distinct`() {
        val source = "- [ ] Ship it\n- [ ] Ship it"
        assertEquals("- [ ] Ship it\n- [x] Ship it", MarkdownSlideParser.toggleTaskListItem(source, 1))
    }

    @Test
    fun `toggle keeps indent, marker kind and uppercase checks`() {
        assertEquals("  * [x] Done", MarkdownSlideParser.toggleTaskListItem("  * [ ] Done", 0))
        assertEquals("1. [x] Done", MarkdownSlideParser.toggleTaskListItem("1. [ ] Done", 0))
        assertEquals("- [ ] Done", MarkdownSlideParser.toggleTaskListItem("- [X] Done", 0))
    }

    @Test
    fun `toggle ignores plain bullets when counting`() {
        val source = "- Plain\n- [ ] Task"
        assertEquals("- Plain\n- [x] Task", MarkdownSlideParser.toggleTaskListItem(source, 0))
    }

    @Test
    fun `an out-of-range index changes nothing`() {
        val source = "- [ ] Only"
        assertEquals(source, MarkdownSlideParser.toggleTaskListItem(source, 1))
        assertEquals(source, MarkdownSlideParser.toggleTaskListItem(source, -1))
        assertEquals("- Plain prose", MarkdownSlideParser.toggleTaskListItem("- Plain prose", 0))
    }

    @Test
    fun `toggle and parse agree on what a task is`() {
        val source = "- [ ] One\n- [x] Two\n- Plain\n* [X] Three"
        val tasks = elements(source).filterIsInstance<SlideElement.TaskList>().flatMap { it.items }
        assertEquals(3, tasks.count { it.checked != null })
        // Toggling each task in turn flips exactly that item's state on re-parse.
        for (index in 0 until 3) {
            val toggled = MarkdownSlideParser.toggleTaskListItem(source, index)
            val after = elements(toggled).filterIsInstance<SlideElement.TaskList>().flatMap { it.items }
            val before = tasks.filter { it.checked != null }
            val flipped = after.filter { it.checked != null }
            assertEquals(before.size, flipped.size)
            assertEquals(
                before.mapIndexed { i, item -> if (i == index) !item.checked!! else item.checked },
                flipped.map { it.checked }
            )
        }
    }

    @Test
    fun `follow-up extraction still reads task lines`() {
        val items = MarkdownSlideParser.extractFollowUpQuestions(
            "# Q\n\n- [ ] What is the throughput? \n- [x] Can we run offline? — Yes"
        )
        assertEquals(2, items.size)
        assertFalse(items[0].isAnswered)
        assertTrue(items[1].isAnswered)
    }
}
