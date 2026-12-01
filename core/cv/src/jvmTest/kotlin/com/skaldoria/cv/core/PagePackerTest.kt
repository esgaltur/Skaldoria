package com.skaldoria.cv.core

import kotlin.test.Test
import kotlin.test.assertEquals

class PagePackerTest {
    @Test
    fun `overflow starts another fixed page without changing order`() {
        val pages = PagePacker.pack(
            items = listOf(
                MeasuredPageItem("a", 40.0),
                MeasuredPageItem("b", 40.0),
                MeasuredPageItem("c", 40.0)
            ),
            pageExtent = 100.0
        )

        assertEquals(listOf(listOf("a", "b"), listOf("c")), pages)
    }

    @Test
    fun `heading moves with following content`() {
        val pages = PagePacker.pack(
            items = listOf(
                MeasuredPageItem("body", 75.0),
                MeasuredPageItem("heading", 15.0, keepWithNext = true),
                MeasuredPageItem("next", 20.0)
            ),
            pageExtent = 100.0
        )

        assertEquals(listOf(listOf("body"), listOf("heading", "next")), pages)
    }

    @Test
    fun `short semantic group moves intact instead of orphaning its final item`() {
        val pages = PagePacker.pack(
            items = listOf(
                MeasuredPageItem("previous", 75.0),
                MeasuredPageItem("Languages", 10.0, keepTogetherGroup = "languages"),
                MeasuredPageItem("English", 10.0, keepTogetherGroup = "languages"),
                MeasuredPageItem("Czech", 10.0, keepTogetherGroup = "languages")
            ),
            pageExtent = 100.0
        )

        assertEquals(
            listOf(listOf("previous"), listOf("Languages", "English", "Czech")),
            pages
        )
    }

    @Test
    fun `a group that would strand only its heading moves intact`() {
        val pages = PagePacker.pack(
            items = listOf(
                MeasuredPageItem("previous", 85.0),
                MeasuredPageItem("Reference", 10.0, keepTogetherGroup = "reference"),
                MeasuredPageItem("On request", 10.0, keepTogetherGroup = "reference")
            ),
            pageExtent = 100.0
        )

        assertEquals(listOf(listOf("previous"), listOf("Reference", "On request")), pages)
    }

    @Test
    fun `a page-sized group splits instead of leaving the page half empty`() {
        // Moving the whole group would leave 50 of 100 empty on the first page. With two or more
        // items on each side of the break nothing is orphaned, so CV-FR-044 has no reason to move it.
        val group = (1..9).map { MeasuredPageItem("item$it", 10.0, keepTogetherGroup = "experience") }
        val pages = PagePacker.pack(
            items = listOf(MeasuredPageItem("summary", 50.0)) + group,
            pageExtent = 100.0
        )

        assertEquals(
            listOf(
                listOf("summary", "item1", "item2", "item3", "item4", "item5"),
                listOf("item6", "item7", "item8", "item9")
            ),
            pages
        )
    }

    @Test
    fun `a chain of kept items moves as one so no heading ends a page`() {
        // Entry heading -> dates -> first bullet. Checking only the next item placed the heading
        // because heading + dates fit, then moved the dates, leaving the heading alone at the bottom.
        val pages = PagePacker.pack(
            items = listOf(
                MeasuredPageItem("body", 70.0),
                MeasuredPageItem("heading", 10.0, keepWithNext = true),
                MeasuredPageItem("dates", 10.0, keepWithNext = true),
                MeasuredPageItem("bullet", 20.0)
            ),
            pageExtent = 100.0
        )

        assertEquals(listOf(listOf("body"), listOf("heading", "dates", "bullet")), pages)
    }

    @Test
    fun `a section is not split straight after its kept headings`() {
        // Section heading and entry heading fit, the entry's dates do not: splitting there would
        // strand both headings, so the section moves whole even though it has many items.
        val section = listOf(
            MeasuredPageItem("Education", 10.0, keepWithNext = true, keepTogetherGroup = "education"),
            MeasuredPageItem("Degree", 10.0, keepWithNext = true, keepTogetherGroup = "education"),
            MeasuredPageItem("dates", 10.0, keepWithNext = true, keepTogetherGroup = "education"),
            MeasuredPageItem("major", 10.0, keepTogetherGroup = "education"),
            MeasuredPageItem("honours", 10.0, keepTogetherGroup = "education")
        )
        val pages = PagePacker.pack(listOf(MeasuredPageItem("previous", 75.0)) + section, pageExtent = 100.0)

        assertEquals(listOf(listOf("previous"), section.map { it.content }), pages)
    }

    @Test
    fun `group larger than a page may split normally`() {
        val pages = PagePacker.pack(
            items = listOf(
                MeasuredPageItem("before", 40.0),
                MeasuredPageItem("one", 60.0, keepTogetherGroup = "large"),
                MeasuredPageItem("two", 60.0, keepTogetherGroup = "large")
            ),
            pageExtent = 100.0
        )

        assertEquals(listOf(listOf("before", "one"), listOf("two")), pages)
    }
}
