package com.skaldoria.site

import org.w3c.dom.HTMLElement
import org.w3c.dom.NodeList

/**
 * Shared suite route definitions and small DOM helpers used across static site controllers.
 */
internal object SuiteRoutes {
    const val DEFAULT_TOOL = "studio"
    val APP_HASH_PATTERN = Regex("""^#/(studio|writer|canvas|cv)(?:[&/]|$)|^#slide=\d+""")
    val TOOL_HASH_PATTERN = Regex("""^#/(studio|writer|canvas|cv)""")

    fun isAppLocation(hash: String, search: String): Boolean {
        if (APP_HASH_PATTERN.containsMatchIn(hash)) return true
        val query = search.removePrefix("?")
        if (query.isEmpty()) return false
        return query.split("&").any { entry ->
            val key = entry.substringBefore("=")
            key == "deck" || key == "audience"
        }
    }

    fun activeToolFromHash(hash: String): String =
        TOOL_HASH_PATTERN.find(hash)?.groupValues?.getOrNull(1) ?: DEFAULT_TOOL
}

internal fun NodeList.toHtmlElements(): List<HTMLElement> =
    (0 until length).mapNotNull { item(it) as? HTMLElement }
