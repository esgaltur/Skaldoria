package com.skaldoria.markdown.models

/**
 * Slide layout types inferred automatically by the Smart Layout Engine
 * or overridden via directives.
 */
enum class SlideLayoutType(val displayName: String) {
    HERO_TITLE("Title / Hero"),
    SECTION_HEADER("Section Header"),
    BULLET_LIST("Bullet List"),
    SPLIT_TEXT_CODE("Split: Text & Code"),
    SPLIT_TEXT_MEDIA("Split: Text & Media"),
    DATA_TABLE("Data Table / Grid"),
    BIG_QUOTE("Big Quote"),
    BIG_METRIC("Hero Metric"),
    FULL_CODE("Full-Bleed Code"),
    DIAGRAM("Architecture / Flow Diagram"),
    MATH_FORMULA("Math Formula / Equation"),
    POLL("Live Audience Poll")
}

/**
 * Visual transition styles between slides.
 */
enum class SlideTransition(val displayName: String) {
    FADE("Smooth Fade"),
    SLIDE_HORIZONTAL("Slide Horizontal"),
    ZOOM("Zoom Scale"),
    VERTICAL_SLIDE("Vertical Push")
}

/**
 * Speaker pacing indicators relative to target talk duration.
 */
enum class PacingStatus(val displayName: String) {
    OFF("Pacing Off"),
    AHEAD("Ahead of Pace"),
    ON_TRACK("On Pace"),
    BEHIND("Behind Pace"),
    OVERTIME("Over Target Time")
}

/**
 * Audience question submitted via the companion portal.
 */
data class AudienceQuestion(
    val id: String,
    val author: String = "Anonymous",
    val text: String,
    val upvotes: Int = 0,
    val isAnswered: Boolean = false,
    val timestamp: Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
)

/**
 * Structured content elements within a slide.
 */
sealed interface SlideElement {
    data class Text(
        val content: String,
        val isLead: Boolean = false
    ) : SlideElement

    data class BulletList(
        val items: List<String>,
        val isOrdered: Boolean = false,
        /**
         * Nesting level per item, parallel to [items]. Empty means every item is at level 0,
         * which keeps flat lists — the overwhelmingly common case — allocation-free.
         */
        val depths: List<Int> = emptyList()
    ) : SlideElement {
        init {
            require(depths.isEmpty() || depths.size == items.size) {
                "depths must be parallel to items: ${depths.size} depths for ${items.size} items"
            }
        }

        fun depthOf(index: Int): Int = depths.getOrElse(index) { 0 }
    }

    /**
     * A GFM task list: `- [ ] open` / `- [x] done`. Distinct from [BulletList] because its
     * items carry check state and render as checkboxes — and on the canvas, toggle the source.
     */
    data class TaskList(
        val items: List<Item>
    ) : SlideElement {
        /**
         * One task item. [checked] is null for a plain bullet sharing the list with tasks;
         * such an item renders with a bullet marker and is not counted when toggling.
         */
        data class Item(
            val text: String,
            val checked: Boolean?,
            val depth: Int = 0
        )
    }

    data class CodeBlock(
        val code: String,
        val language: String = "kotlin",
        val highlightedLines: Set<Int> = emptySet()
    ) : SlideElement

    data class Table(
        val headers: List<String>,
        val rows: List<List<String>>
    ) : SlideElement

    data class Quote(
        val quote: String,
        val author: String? = null
    ) : SlideElement

    data class Image(
        val url: String,
        val altText: String = "",
        val caption: String? = null
    ) : SlideElement

    data class Metric(
        val value: String,
        val label: String
    ) : SlideElement

    data class MermaidDiagram(
        val code: String,
        val diagramType: String = "flowchart"
    ) : SlideElement

    data class MathFormula(
        val formula: String,
        val isBlock: Boolean = true
    ) : SlideElement

    data class Poll(
        val question: String,
        val options: List<String>
    ) : SlideElement
}

/**
 * Represents a single self-contained presentation slide.
 */
data class Slide(
    val index: Int,
    val title: String,
    val subtitle: String? = null,
    val layoutType: SlideLayoutType,
    val elements: List<SlideElement>,
    val notes: List<String> = emptyList(),
    val customBackground: String? = null,
    val customTransition: SlideTransition? = null,
    /**
     * DEL-11: how long this slide is budgeted, in seconds, or null to take an even share.
     *
     * The pacing model divided the target duration by the slide count, so a title card and a
     * fifteen-line code walkthrough were allotted the same time — which is why the gauge read
     * "behind" early in almost every real talk. Declared per slide with `<!-- pace: 90s -->`.
     */
    val paceSeconds: Long? = null,
    /**
     * Inclusive line range in the source markdown that produced this slide.
     *
     * COR-1: slide editing used to re-derive boundaries with its own splitter, which
     * disagreed with the parser (it missed `##` heading splits and `----` rules), so
     * `deleteSlide` silently edited the wrong slide or did nothing. The parser is now
     * the single source of truth for where a slide begins and ends; `SlideDocument`
     * drives every structural edit off this range.
     *
     * Empty for slides not produced by the parser (synthetic placeholders, tests).
     */
    val sourceLineRange: IntRange = IntRange.EMPTY,
    /**
     * False when the source declared no title and [title] is a generated placeholder
     * ("Slide 4", "Presentation Title").
     *
     * Layouts that suppress placeholder titles used to test `title.startsWith("Slide ")`, which
     * also hid real headings such as "Slide transitions". Whether a title was written is a fact
     * the parser knows, so it records it rather than leaving the renderer to guess from the text.
     */
    val hasAuthoredTitle: Boolean = true
)
