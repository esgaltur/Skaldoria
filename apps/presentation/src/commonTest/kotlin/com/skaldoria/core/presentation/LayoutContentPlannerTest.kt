package com.skaldoria.core.presentation

import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.markdown.models.SlideLayoutType
import com.skaldoria.markdown.parser.MarkdownSlideParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LayoutContentPlannerTest {

    /** One of every element kind, plus a duplicate paragraph to prove identity-based splitting. */
    private val everyKind: List<SlideElement> = listOf(
        SlideElement.Text("Intro"),
        SlideElement.BulletList(listOf("a", "b"), isOrdered = true),
        SlideElement.CodeBlock(code = "val x = 1", language = "kotlin"),
        SlideElement.Table(headers = listOf("h"), rows = listOf(listOf("v"))),
        SlideElement.Quote(quote = "Q", author = "A"),
        SlideElement.Image(url = "pic.png", altText = "pic"),
        SlideElement.Metric(value = "42%", label = "growth"),
        SlideElement.MermaidDiagram(code = "graph TD; A-->B", diagramType = "flowchart"),
        SlideElement.MathFormula(formula = "E = mc^2"),
        SlideElement.Poll(question = "Which?", options = listOf("x", "y")),
        SlideElement.CodeBlock(code = "val y = 2", language = "kotlin"),
        SlideElement.Text("Intro")
    )

    private fun slide(layout: SlideLayoutType, elements: List<SlideElement> = everyKind, subtitle: String? = null) =
        Slide(index = 0, title = "T", subtitle = subtitle, layoutType = layout, elements = elements)

    @Test
    fun `every layout renders every element - featured plus remainder is the whole slide`() {
        for (layout in SlideLayoutType.entries) {
            for (subtitle in listOf(null, "Sub")) {
                val plan = LayoutContentPlanner.plan(slide(layout, subtitle = subtitle))
                val rendered = plan.featured + plan.remainder
                assertEquals(everyKind.size, rendered.size, "$layout dropped or duplicated an element")
                everyKind.forEach { element ->
                    assertTrue(rendered.any { it === element }, "$layout lost $element")
                }
            }
        }
    }

    @Test
    fun `the remainder keeps authored order`() {
        for (layout in SlideLayoutType.entries) {
            val plan = LayoutContentPlanner.plan(slide(layout))
            val expected = everyKind.filter { element -> plan.featured.none { it === element } }
            assertEquals(expected, plan.remainder, "$layout reordered its remainder")
        }
    }

    @Test
    fun `split code features only the first code block - the second one flows`() {
        val plan = LayoutContentPlanner.plan(slide(SlideLayoutType.SPLIT_TEXT_CODE))
        assertSame(everyKind[2], plan.featured.single())
        assertTrue(plan.remainder.any { it === everyKind[10] })
    }

    @Test
    fun `two duplicate paragraphs are both kept when one is featured`() {
        val first = SlideElement.Text("same")
        val second = SlideElement.Text("same")
        val plan = LayoutContentPlanner.plan(slide(SlideLayoutType.BIG_QUOTE, listOf(first, second)))
        assertSame(first, plan.featured.single())
        assertSame(second, plan.remainder.single())
    }

    @Test
    fun `a lone table is featured but a table with company joins the flow`() {
        val table = SlideElement.Table(headers = listOf("h"), rows = emptyList())
        assertEquals(listOf<SlideElement>(table), LayoutContentPlanner.plan(slide(SlideLayoutType.DATA_TABLE, listOf(table))).featured)

        val mixed = LayoutContentPlanner.plan(slide(SlideLayoutType.DATA_TABLE, listOf(SlideElement.Text("t"), table)))
        assertTrue(mixed.featured.isEmpty())
        assertEquals(2, mixed.remainder.size)
    }

    @Test
    fun `a metric slide without a metric takes its label from the subtitle before the first paragraph`() {
        val text = SlideElement.Text("label")
        assertSame(text, LayoutContentPlanner.plan(slide(SlideLayoutType.BIG_METRIC, listOf(text))).featured.single())
        assertTrue(LayoutContentPlanner.plan(slide(SlideLayoutType.BIG_METRIC, listOf(text), subtitle = "S")).featured.isEmpty())
    }

    @Test
    fun `two code blocks without prose classify as a bullet list and are both rendered`() {
        // The regression this planner exists for: BulletListSlide drew bullets, text and maths
        // only, so a before/after code comparison rendered as an empty slide.
        val parsed = MarkdownSlideParser.parse(
            "# Deck\n\n---\n\n## Before and after\n\n```kotlin\nval a = 1\n```\n\n```kotlin\nval a = 2\n```"
        ).last()
        val plan = LayoutContentPlanner.plan(parsed)
        assertEquals(2, (plan.featured + plan.remainder).count { it is SlideElement.CodeBlock })
    }
}
