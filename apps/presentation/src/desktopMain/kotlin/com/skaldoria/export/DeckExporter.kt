package com.skaldoria.export

import com.skaldoria.core.io.AtomicFileWriter
import com.skaldoria.core.ports.PrintableDeckSource
import com.skaldoria.markdown.models.Slide
import com.skaldoria.state.PresentationState
import com.skaldoria.theme.PresentationTheme
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * High-resolution multi-format deck exporter.
 * Supports direct PDF export, printable web presentations, and PNG image bundles (ZIP).
 */
object DeckExporter {

    /** How long a timed-out browser gets to shut down cleanly before it is killed. */
    private const val TERMINATE_GRACE_SECONDS = 3L

    /**
     * Direct 1-click export to a native vector PDF, via headless Chromium/Edge when one is
     * available, falling back to printable HTML otherwise.
     *
     * PRF-5: the file dialog must stay on the calling (UI) thread, but everything after it
     * — rendering, a 15-second `waitFor`, and image encoding — is moved onto [Dispatchers.IO].
     * Previously the whole thing blocked the UI, freezing the app for up to 15 seconds.
     *
     * @param onSaved invoked on the IO thread once the file exists; marshal to the UI
     *   yourself if you touch Compose state.
     */
    fun exportPdf(state: PresentationState, onSaved: (File) -> Unit, onFailed: (String) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Export Presentation as PDF", FileDialog.SAVE)
        dialog.file = "presentation_deck.pdf"
        dialog.isVisible = true

        val dir = dialog.directory
        val filename = dialog.file
        if (dir != null && filename != null) {
            // Snapshot what the background job needs before leaving the UI thread.
            exportScope.launch { reportingFailure("PDF export", onFailed) { exportPdfTo(dir, filename, state, onSaved) } }
        }
    }

    /**
     * PRF-5: export work runs here rather than on the UI thread.
     *
     * F-20: `SupervisorJob` keeps one failed export from killing the others, but nothing
     * cancelled this scope, so the work had no owner and shutdown could not reclaim it.
     * [dispose] is called from the composition root when the app closes.
     */
    private val exportScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** True while the exporter can still accept work. */
    val isActive: Boolean
        get() = exportScope.isActive

    /** Cancels any in-flight export. Call at application shutdown. */
    fun dispose() {
        exportScope.cancel()
    }

    /**
     * Ends a headless browser that outlived its timeout, politely first.
     *
     * `destroy()` lets Chromium flush and close the PDF it was writing; only a process that
     * ignores that gets `destroyForcibly()`. Killing outright risks leaving a half-written PDF
     * in the user's output directory looking like a successful export.
     */
    private fun terminate(process: Process) {
        process.destroy()
        if (!process.waitFor(TERMINATE_GRACE_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
        }
    }

    private fun exportPdfTo(dir: String, filename: String, state: PresentationState, onSaved: (File) -> Unit) {
        val targetPdf = File(dir, if (filename.endsWith(".pdf", ignoreCase = true)) filename else "$filename.pdf")

        // 1. Generate clean print HTML to temp file
        val tempHtml = File.createTempFile("skaldoria_deck_", ".html")
        tempHtml.deleteOnExit()
        val htmlContent = generatePrintableHtml(state, autoTriggerPrint = false)
        tempHtml.writeText(htmlContent, Charsets.UTF_8)

        // 2. Attempt Headless Chromium/Edge Vector PDF Rendering
        val browserBinary = findHeadlessBrowser()
        if (browserBinary != null) {
            var process: Process? = null
            try {
                // EXP-5: the child writes progress to stderr. Left undrained, the pipe
                // buffer fills, the browser blocks forever, waitFor() times out, and
                // the code silently degrades to the HTML path — the cause of PDF
                // export "randomly" producing HTML instead.
                process = ProcessBuilder(
                    browserBinary.absolutePath,
                    "--headless=new",
                    "--disable-gpu",
                    "--allow-file-access-from-files",
                    "--no-pdf-header-footer",
                    "--print-to-pdf=${targetPdf.absolutePath}",
                    tempHtml.toURI().toString()
                )
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()

                val finished = process.waitFor(15, TimeUnit.SECONDS)
                if (finished && targetPdf.exists() && targetPdf.length() > 0) {
                    onSaved(targetPdf)
                    try {
                        Desktop.getDesktop().open(targetPdf)
                    } catch (_: Exception) {}
                    return
                }
            } catch (_: Exception) {
                // Fallback below
            } finally {
                // EXP-7: a browser that did not finish inside the timeout was left running.
                // It still holds the temp HTML and is still writing `targetPdf`, so the
                // fallback below raced a live process over the user's output directory, and
                // every timed-out export leaked a headless browser for the session's lifetime.
                process?.takeIf { it.isAlive }?.let(::terminate)
            }
        }

        // 3. Fallback: Save printable HTML and open default browser with auto-print
        val fallbackHtml = File(dir, targetPdf.nameWithoutExtension + ".html")
        AtomicFileWriter.write(fallbackHtml, generatePrintableHtml(state, autoTriggerPrint = true))
        onSaved(fallbackHtml)
        try {
            Desktop.getDesktop().browse(fallbackHtml.toURI())
        } catch (_: Exception) {}
    }

    /**
     * Exports the deck as one self-contained, keyboard-driven HTML slideshow ([SlideshowHtml]).
     *
     * Rendering maths and diagrams to embedded images is real work, so — like the PDF and ZIP
     * exports (PRF-5) — it runs off the UI thread on a snapshot of the deck taken here.
     *
     * @param onFailed invoked on the IO thread with a user-facing message if the export fails.
     */
    fun exportHtmlDeck(source: PrintableDeckSource, onSaved: (File) -> Unit, onFailed: (String) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Export Presentation as HTML Deck", FileDialog.SAVE)
        dialog.file = "presentation.html"
        dialog.isVisible = true

        val dir = dialog.directory
        val filename = dialog.file
        if (dir != null && filename != null) {
            val target = File(dir, if (filename.endsWith(".html", ignoreCase = true)) filename else "$filename.html")
            val snapshot = DeckSnapshot(source.currentTheme, source.slides, source.deckBaseDir)
            exportScope.launch {
                reportingFailure("HTML export", onFailed) {
                    AtomicFileWriter.write(target, SlideshowHtml.generate(snapshot))
                    onSaved(target)
                }
            }
        }
    }

    /** An immutable copy of what an export reads, so edits during the export cannot reach it. */
    private class DeckSnapshot(
        override val currentTheme: PresentationTheme,
        override val slides: List<Slide>,
        override val deckBaseDir: File?
    ) : PrintableDeckSource

    /**
     * Exports every slide as a 1080p PNG inside a ZIP archive, drawn by the same composables
     * as the deck window ([SlideImageRenderer]).
     *
     * PRF-5: rendering runs off the UI thread. The deck is snapshotted first, on the UI thread,
     * so an edit made while the export runs cannot leave the archive half old and half new.
     *
     * @param onFailed invoked on the IO thread with a user-facing message if the export fails.
     */
    fun exportImageBundleZip(state: PresentationState, onSaved: (File) -> Unit, onFailed: (String) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Export Slide Images as ZIP", FileDialog.SAVE)
        dialog.file = "skaldoria_slides.zip"
        dialog.isVisible = true

        val dir = dialog.directory
        val filename = dialog.file
        if (dir != null && filename != null) {
            val target = File(dir, if (filename.endsWith(".zip", ignoreCase = true)) filename else "$filename.zip")
            val slides = state.slides
            val theme = state.currentTheme
            val baseDir = state.deckBaseDir
            exportScope.launch {
                reportingFailure("Image export", onFailed) {
                    writeImageBundle(target, slides, theme, baseDir)
                    onSaved(target)
                }
            }
        }
    }

    /**
     * EXP-6 / COR-17: the archive is published atomically. A render or disk failure part-way
     * through used to leave a truncated ZIP at the user's chosen path, replacing any earlier
     * good export with one that would not open.
     */
    internal fun writeImageBundle(target: File, slides: List<Slide>, theme: PresentationTheme, baseDir: File?) {
        AtomicFileWriter.write(target) { output ->
            ZipOutputStream(output).use { zipOut ->
                slides.forEachIndexed { index, slide ->
                    zipOut.putNextEntry(ZipEntry(String.format("slide_%02d.png", index + 1)))
                    zipOut.write(SlideImageRenderer.renderPng(slide, theme, slides.size, baseDir))
                    zipOut.closeEntry()
                }
            }
        }
    }

    /**
     * Exports finish on a background thread, where an exception used to end the coroutine
     * with nothing shown: the menu item simply appeared to do nothing. Every failure the user
     * can act on — a full disk, a locked file, a slide that cannot be rendered — is reported.
     */
    private inline fun reportingFailure(operation: String, onFailed: (String) -> Unit, block: () -> Unit) {
        try {
            block()
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            onFailed("$operation failed: ${failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName}")
        }
    }

    private fun findHeadlessBrowser(): File? {
        val candidates = listOf(
            // Windows Edge / Chrome paths
            File("C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"),
            File("C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe"),
            File("C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe"),
            File("C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe"),
            File(System.getenv("LOCALAPPDATA") ?: "", "Microsoft\\Edge\\Application\\msedge.exe"),
            File(System.getenv("LOCALAPPDATA") ?: "", "Google\\Chrome\\Application\\chrome.exe"),
            // Linux Chromium / Chrome paths
            File("/usr/bin/google-chrome"),
            File("/usr/bin/google-chrome-stable"),
            File("/usr/bin/chromium"),
            File("/usr/bin/chromium-browser"),
            File("/usr/bin/microsoft-edge"),
            File("/snap/bin/chromium"),
            // macOS paths
            File("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"),
            File("/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge")
        )
        return candidates.firstOrNull { it.exists() && it.canExecute() }
    }

    /**
     * @param slideIndices the slides to include, all of them by default. A phone following the
     *   talk is sent one slide at a time, so it never holds a slide the room has not seen.
     */
    fun generatePrintableHtml(
        state: PrintableDeckSource,
        autoTriggerPrint: Boolean = true,
        slideIndices: IntRange = state.slides.indices
    ): String {
        val theme = state.currentTheme
        val bgHex = SlideHtml.cssHex(theme.background)
        val surfaceHex = SlideHtml.cssHex(theme.surface)
        val textHex = SlideHtml.cssHex(theme.textPrimary)
        val primaryHex = SlideHtml.cssHex(theme.primary)
        val mutedHex = SlideHtml.cssHex(theme.textMuted)

        val slidesHtml = state.slides.slice(slideIndices).joinToString("\n") { slide ->
            val elementsHtml = SlideHtml.elements(slide, theme, state.deckBaseDir)

            """
            <div class="slide">
                <div class="slide-content">
                    <h1>${SlideHtml.escape(slide.title)}</h1>
                    ${slide.subtitle?.let { "<h3>${SlideHtml.escape(it)}</h3>" } ?: ""}
                    $elementsHtml
                </div>
                <div class="slide-footer">
                    <span>${slide.layoutType.displayName} · Skaldoria ${com.skaldoria.BuildInfo.DISPLAY_VERSION}</span>
                    <span>${slide.index + 1} / ${state.slides.size}</span>
                </div>
            </div>
            """.trimIndent()
        }

        val autoPrintScript = if (autoTriggerPrint) """
            <script>
                window.addEventListener('load', () => {
                    setTimeout(() => window.print(), 800);
                });
            </script>
        """ else ""

        return """
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8">
    <title>Skaldoria Presentation</title>
    <!--
      OUT-01: this document is self-contained and loads nothing over the network.
      Maths and diagrams are rendered by Skaldoria itself at export time and embedded as
      images, so the deck displays identically on an air-gapped machine. It previously pulled
      KaTeX and Mermaid from a CDN, which meant an exported deck degraded to raw source in
      exactly the situation an offline export is for.
    -->
    <style>
        @page { size: 16in 9in; margin: 0; }
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: $bgHex; color: $textHex; }
        .slide { width: 100vw; height: 100vh; page-break-after: always; page-break-inside: avoid; padding: 5vw; display: flex; flex-direction: column; justify-content: space-between; background: $bgHex; border-bottom: 2px solid $surfaceHex; }
        h1 { font-size: 3.2rem; color: $primaryHex; margin-bottom: 0.5rem; }
        h3 { font-size: 1.8rem; color: $mutedHex; margin-bottom: 1.5rem; }
        p, li { font-size: 1.6rem; line-height: 1.6; margin-bottom: 0.8rem; }
        ul, ol { padding-left: 2rem; }
        /* Diagrams and maths are embedded at 2x for sharp print; without a bound their intrinsic
           width (2200px) ran off the right edge of every 16in page. */
        img { display: block; max-width: 100%; max-height: 60vh; height: auto; object-fit: contain; margin: 1rem auto; }
        details { margin-top: 0.5rem; color: $mutedHex; }
        table { border-collapse: collapse; width: 100%; font-size: 1.3rem; margin: 1rem 0; }
        th, td { padding: 0.6rem 1rem; text-align: left; border-bottom: 1px solid $surfaceHex; }
        th { color: $primaryHex; }
        pre { background: $surfaceHex; padding: 1.5rem; border-radius: 12px; font-family: monospace; font-size: 1.3rem; margin: 1rem 0; }
        blockquote { border-left: 4px solid $primaryHex; padding-left: 1.5rem; font-style: italic; font-size: 2rem; margin: 1.5rem 0; }
        .metric-val { font-size: 4.5rem; font-weight: bold; color: $primaryHex; display: block; }
        .metric-lbl { font-size: 1.6rem; color: $mutedHex; }
        .mermaid { background: $surfaceHex; padding: 1.5rem; border-radius: 12px; margin: 1.5rem 0; display: flex; justify-content: center; }
        .math-block { background: $surfaceHex; padding: 2rem; border-radius: 12px; margin: 1.5rem 0; font-size: 2.2rem; display: flex; justify-content: center; color: $primaryHex; }
        .slide-footer { display: flex; justify-content: space-between; font-family: monospace; font-size: 1.1rem; color: $mutedHex; border-top: 1px solid $surfaceHex; padding-top: 1rem; }
        @media print {
            body { -webkit-print-color-adjust: exact; print-color-adjust: exact; }
            .slide { width: 16in; height: 9in; border: none; page-break-after: always; page-break-inside: avoid; }
        }
    </style>
</head>
<body>
    $slidesHtml
    $autoPrintScript
</body>
</html>
        """.trimIndent()
    }
}
