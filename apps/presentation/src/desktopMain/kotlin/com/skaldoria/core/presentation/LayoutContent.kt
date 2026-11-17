package com.skaldoria.core.presentation

import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.markdown.models.SlideLayoutType

/**
 * How a layout divides a slide's elements.
 *
 * [featured] are the elements the layout places in its signature position — the code panel of
 * a split slide, the quote card, the poll bars. [remainder] is everything else, in authored
 * order, which the layout hands to the shared element flow.
 *
 * **Invariant:** `featured + remainder` is exactly the slide's elements. Each layout used to pick
 * the element kinds it knew about and silently drop the rest — two code blocks on one slide
 * classified as a bullet list and vanished, an image beside a quote disappeared, and an author
 * who forced `layout: code` lost every paragraph. The parser produced that content; nothing
 * rendered it, and nothing reported it.
 */
data class LayoutContent(
    val featured: List<SlideElement>,
    val remainder: List<SlideElement>
) {
    inline fun <reified T : SlideElement> featuredOf(): T? = featured.firstOrNull { it is T } as T?
}

/**
 * Decides [LayoutContent] for every [SlideLayoutType].
 *
 * Pure and exhaustive over the closed layout enum, so adding a layout fails to compile here
 * until its featured content is declared — and the invariant is unit-tested over every layout,
 * which a composable cannot be.
 */
object LayoutContentPlanner {

    fun plan(slide: Slide): LayoutContent {
        val elements = slide.elements
        val featured: List<SlideElement> = when (slide.layoutType) {
            SlideLayoutType.HERO_TITLE,
            SlideLayoutType.SECTION_HEADER -> elements.filterIsInstance<SlideElement.Text>()

            // These style or order everything themselves through the flow.
            SlideLayoutType.BULLET_LIST,
            SlideLayoutType.MATH_FORMULA -> emptyList()

            SlideLayoutType.SPLIT_TEXT_CODE,
            SlideLayoutType.FULL_CODE -> elements.firstOfType<SlideElement.CodeBlock>()

            SlideLayoutType.SPLIT_TEXT_MEDIA -> elements.firstOfType<SlideElement.Image>()
            SlideLayoutType.DIAGRAM -> elements.firstOfType<SlideElement.MermaidDiagram>()
            SlideLayoutType.POLL -> elements.firstOfType<SlideElement.Poll>()

            // A lone table gets the full-height card; beside anything else it joins the flow,
            // so content keeps its authored order.
            SlideLayoutType.DATA_TABLE -> elements.singleOrNull()?.takeIf { it is SlideElement.Table }
                .let(::listOfNotNull)

            // Without a quote element the title is the quote and the first paragraph its author.
            SlideLayoutType.BIG_QUOTE -> elements.firstOfType<SlideElement.Quote>()
                .ifEmpty { elements.firstOfType<SlideElement.Text>() }

            // Without a metric the title is the value; the label is the subtitle, or failing
            // that the first paragraph.
            SlideLayoutType.BIG_METRIC -> elements.firstOfType<SlideElement.Metric>().ifEmpty {
                if (slide.subtitle == null) elements.firstOfType<SlideElement.Text>() else emptyList()
            }
        }
        return LayoutContent(featured = featured, remainder = elements.withoutInstances(featured))
    }

    private inline fun <reified T : SlideElement> List<SlideElement>.firstOfType(): List<SlideElement> =
        listOfNotNull(firstOrNull { it is T })

    /**
     * By identity, not equality: two identical paragraphs on one slide are two paragraphs, and
     * featuring one must not swallow the other.
     */
    private fun List<SlideElement>.withoutInstances(featured: List<SlideElement>): List<SlideElement> =
        filterNot { element -> featured.any { it === element } }
}
