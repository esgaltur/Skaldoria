package com.skaldoria.cv.core

data class MeasuredPageItem<T>(
    val content: T,
    val extent: Double,
    val keepWithNext: Boolean = false,
    val keepTogetherGroup: String? = null
) {
    init {
        require(extent >= 0.0) { "Page item extent must not be negative" }
    }
}

/**
 * Packs already measured content without changing its order or stranding marked headings.
 *
 * Two cohesion rules (CV-FR-044), and nothing more:
 * - **Keep with next is transitive.** An item marked [MeasuredPageItem.keepWithNext] stays on the
 *   page of the first following item that is not, so an entry heading, its dates and its first
 *   bullet move together rather than leaving the heading alone at the bottom of a page.
 * - **A group splits only without orphans or widows.** When a [MeasuredPageItem.keepTogetherGroup]
 *   that fits on one page does not fit in the space left, it moves whole only if splitting would
 *   leave fewer than [MIN_ITEMS_PER_SIDE] of its items on either side of the break. Moving every
 *   such group whole used to push a nearly page-long section to the next page and leave the
 *   previous one half empty.
 */
object PagePacker {
    private const val MIN_ITEMS_PER_SIDE = 2

    fun <T> pack(items: List<MeasuredPageItem<T>>, pageExtent: Double): List<List<T>> {
        require(pageExtent > 0.0) { "Page extent must be positive" }
        if (items.isEmpty()) return listOf(emptyList())

        val pages = mutableListOf<MutableList<T>>()
        var page = mutableListOf<T>()
        var used = 0.0

        fun breakPage() {
            pages += page
            page = mutableListOf()
            used = 0.0
        }

        items.forEachIndexed { index, item ->
            if (page.isNotEmpty() && startsGroup(items, index)) {
                val group = groupFrom(items, index)
                val groupExtent = group.sumOf { it.extent }
                val available = pageExtent - used
                if (groupExtent <= pageExtent && groupExtent > available && !splitsCleanly(group, available)) {
                    breakPage()
                }
            }
            if (page.isNotEmpty() && used + cohesiveExtent(items, index) > pageExtent) {
                breakPage()
            }
            page += item.content
            used += item.extent
        }
        if (page.isNotEmpty()) pages += page
        return pages
    }

    private fun startsGroup(items: List<MeasuredPageItem<*>>, index: Int): Boolean {
        val group = items[index].keepTogetherGroup ?: return false
        return index == 0 || items[index - 1].keepTogetherGroup != group
    }

    private fun <T> groupFrom(items: List<MeasuredPageItem<T>>, index: Int): List<MeasuredPageItem<T>> {
        val group = items[index].keepTogetherGroup
        var end = index
        while (end < items.size && items[end].keepTogetherGroup == group) end++
        return items.subList(index, end)
    }

    /** The item's extent plus every item its keep-with-next chain binds it to. */
    private fun cohesiveExtent(items: List<MeasuredPageItem<*>>, index: Int): Double {
        var extent = 0.0
        var cursor = index
        while (cursor < items.size) {
            extent += items[cursor].extent
            if (!items[cursor].keepWithNext) break
            cursor++
        }
        return extent
    }

    /**
     * Whether breaking [group] after the items that fit in [available] leaves at least
     * [MIN_ITEMS_PER_SIDE] on each side. Kept items at the end of the fitting run do not count:
     * they would follow their successor to the next page anyway.
     */
    private fun splitsCleanly(group: List<MeasuredPageItem<*>>, available: Double): Boolean {
        var fitting = 0
        var extent = 0.0
        while (fitting < group.size && extent + group[fitting].extent <= available) {
            extent += group[fitting].extent
            fitting++
        }
        while (fitting > 0 && group[fitting - 1].keepWithNext) fitting--
        return fitting >= MIN_ITEMS_PER_SIDE && group.size - fitting >= MIN_ITEMS_PER_SIDE
    }
}
