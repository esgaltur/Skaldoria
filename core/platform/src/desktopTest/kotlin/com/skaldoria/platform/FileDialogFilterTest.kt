package com.skaldoria.platform

import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileDialogFilterTest {

    @Test
    fun `studio open filter matches markdown and project extensions case-insensitively`() {
        val filter = SkaldoriaFileFilters.StudioOpen

        assertEquals(listOf("md", "markdown", "mdpres", "mdproj", "json"), filter.normalizedExtensions)
        assertEquals("*.md;*.markdown;*.mdpres;*.mdproj;*.json", filter.windowsWildcardPattern())
        assertEquals(".md,.markdown,.mdpres,.mdproj,.json", filter.browserAccept())

        assertTrue(filter.matches("talk.md"))
        assertTrue(filter.matches("TALK.MD"))
        assertTrue(filter.matches("notes.markdown"))
        assertTrue(filter.matches("deck.mdpres"))
        assertTrue(filter.matches("deck.mdproj"))
        assertTrue(filter.matches("Deck.MDPROJ"))
        assertTrue(filter.matches("deck.json"))

        assertFalse(filter.matches("photo.png"))
        assertFalse(filter.matches("archive.zip"))
        assertFalse(filter.matches("README"))
        assertFalse(filter.matches("notes.md.bak"))
    }

    @Test
    fun `suite presets cover writer canvas cv and export formats`() {
        assertEquals("*.md;*.markdown;*.txt", SkaldoriaFileFilters.WriterOpen.windowsWildcardPattern())
        assertEquals(".md,.markdown,.txt", SkaldoriaFileFilters.WriterOpen.browserAccept())

        assertEquals("*.md;*.markdown", SkaldoriaFileFilters.Markdown.windowsWildcardPattern())
        assertEquals(".md,.markdown", SkaldoriaFileFilters.Markdown.browserAccept())

        assertEquals("*.canvas;*.json", SkaldoriaFileFilters.CanvasOpen.windowsWildcardPattern())
        assertEquals(".canvas,.json", SkaldoriaFileFilters.CanvasOpen.browserAccept())

        assertEquals("*.canvas", SkaldoriaFileFilters.CanvasSave.windowsWildcardPattern())
        assertEquals("pdf", SkaldoriaFileFilters.Pdf.defaultExtension)
        assertEquals("html", SkaldoriaFileFilters.Html.defaultExtension)
        assertEquals("zip", SkaldoriaFileFilters.Zip.defaultExtension)
    }

    @Test
    fun `custom filter normalizes dots casing whitespace and duplicates`() {
        val filter = FileTypeFilter("Custom", listOf(" .MD ", "md", ".MdProj", "JSON", ""))

        assertEquals(listOf("md", "mdproj", "json"), filter.normalizedExtensions)
        assertEquals("md", filter.defaultExtension)
        assertEquals("*.md;*.mdproj;*.json", filter.windowsWildcardPattern())
    }

    @Test
    fun `ensureExtension appends default extension only when file does not already match`() {
        val dir = File("C:/temp")
        assertEquals(
            File(dir, "slides.md"),
            DesktopFileDialogs.ensureExtension(File(dir, "slides"), SkaldoriaFileFilters.Markdown)
        )
        assertEquals(
            File(dir, "slides.markdown"),
            DesktopFileDialogs.ensureExtension(File(dir, "slides.markdown"), SkaldoriaFileFilters.Markdown)
        )
        assertEquals(
            File(dir, "SLIDES.MD"),
            DesktopFileDialogs.ensureExtension(File(dir, "SLIDES.MD"), SkaldoriaFileFilters.Markdown)
        )
        assertEquals(
            File(dir, "board.canvas"),
            DesktopFileDialogs.ensureExtension(File(dir, "board"), SkaldoriaFileFilters.CanvasSave)
        )
    }

    @Test
    fun `configureOpenDialog sets windows wildcard on Windows and omits it on macOS and Linux`() {
        if (GraphicsEnvironment.isHeadless()) return

        val winDialog = FileDialog(null as Frame?, "Open", FileDialog.LOAD)
        DesktopFileDialogs.configureOpenDialog(winDialog, SkaldoriaFileFilters.StudioOpen, osName = "Windows 11")
        assertEquals("*.md;*.markdown;*.mdpres;*.mdproj;*.json", winDialog.file)
        assertTrue(winDialog.filenameFilter.accept(File("."), "deck.mdproj"))
        assertFalse(winDialog.filenameFilter.accept(File("."), "image.png"))

        val macDialog = FileDialog(null as Frame?, "Open", FileDialog.LOAD)
        DesktopFileDialogs.configureOpenDialog(macDialog, SkaldoriaFileFilters.StudioOpen, osName = "Mac OS X")
        assertNull(macDialog.file)
        assertTrue(macDialog.filenameFilter.accept(File("."), "deck.mdpres"))
        assertFalse(macDialog.filenameFilter.accept(File("."), "image.png"))

        val linuxDialog = FileDialog(null as Frame?, "Open", FileDialog.LOAD)
        DesktopFileDialogs.configureOpenDialog(linuxDialog, SkaldoriaFileFilters.CanvasOpen, osName = "Linux")
        assertNull(linuxDialog.file)
        assertTrue(linuxDialog.filenameFilter.accept(File("."), "diagram.canvas"))
        assertTrue(linuxDialog.filenameFilter.accept(File("."), "diagram.json"))
        assertFalse(linuxDialog.filenameFilter.accept(File("."), "notes.md"))
    }
}
