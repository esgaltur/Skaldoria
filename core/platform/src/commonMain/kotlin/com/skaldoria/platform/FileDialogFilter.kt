package com.skaldoria.platform

/**
 * Declarative file-type filter shared by desktop and browser open/save pickers.
 *
 * Extensions are stored normalized (lowercase, without a leading dot), e.g. `"md"`, `"mdpres"`.
 */
data class FileTypeFilter(
    val description: String,
    val extensions: List<String>
) {
    val normalizedExtensions: List<String> = extensions
        .map { it.trim().removePrefix(".").lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()

    init {
        require(description.isNotBlank()) { "FileTypeFilter requires a non-blank description" }
        require(normalizedExtensions.isNotEmpty()) { "FileTypeFilter requires at least one extension" }
    }

    /** Primary extension appended when a save dialog returns a filename with no matching suffix. */
    val defaultExtension: String
        get() = normalizedExtensions.first()

    /** True when [fileName] ends with one of [normalizedExtensions] (case-insensitive). */
    fun matches(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return ext.isNotEmpty() && ext in normalizedExtensions
    }

    /** Semicolon-delimited Windows wildcard pattern (`*.md;*.mdpres;*.mdproj`) for `FileDialog.file`. */
    fun windowsWildcardPattern(): String =
        normalizedExtensions.joinToString(";") { "*.$it" }

    /** Comma-delimited dot-prefixed accept string (`.md,.mdpres,.mdproj`) for browser pickers. */
    fun browserAccept(): String =
        normalizedExtensions.joinToString(",") { ".$it" }
}

/** Canonical file-type filters across all Skaldoria suite tools. */
object SkaldoriaFileFilters {
    val StudioOpen = FileTypeFilter(
        description = "Markdown & Deck Projects",
        extensions = listOf("md", "markdown", "mdpres", "mdproj", "json")
    )
    val Markdown = FileTypeFilter(
        description = "Markdown Files",
        extensions = listOf("md", "markdown")
    )
    val WriterOpen = FileTypeFilter(
        description = "Markdown & Text Documents",
        extensions = listOf("md", "markdown", "txt")
    )
    val CanvasOpen = FileTypeFilter(
        description = "Skaldoria Canvas",
        extensions = listOf("canvas", "json")
    )
    val CanvasSave = FileTypeFilter(
        description = "Skaldoria Canvas",
        extensions = listOf("canvas")
    )
    val Pdf = FileTypeFilter(
        description = "PDF Document",
        extensions = listOf("pdf")
    )
    val Html = FileTypeFilter(
        description = "HTML Presentation",
        extensions = listOf("html", "htm")
    )
    val Zip = FileTypeFilter(
        description = "ZIP Archive",
        extensions = listOf("zip")
    )
}
