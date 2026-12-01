@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.export

import com.skaldoria.core.json.Json
import com.skaldoria.core.ports.PrintableDeckSource
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.platform.*
import com.skaldoria.state.PresentationState
import com.skaldoria.ui.components.browserImageData
import com.skaldoria.ui.components.loadBrowserImage
import kotlinx.coroutines.*
import kotlin.io.encoding.Base64

actual object DeckExporter {
    actual fun exportPdf(state: PresentationState, onSaved: (LocalFile) -> Unit, onFailed: (String) -> Unit) = BrowserDeckExports.pdf(state, onFailed)
    actual fun exportImageBundleZip(state: PresentationState, onSaved: (LocalFile) -> Unit, onFailed: (String) -> Unit) = BrowserDeckExports.images(state, onSaved, onFailed)
}

/** Coordinates asynchronous assets with the common HTML and Compose renderers. */
object BrowserDeckExports {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private suspend fun preload(source: PrintableDeckSource) {
        for (image in source.slides.flatMap { it.elements }.filterIsInstance<SlideElement.Image>()) loadBrowserImage(image.url, source.deckBaseDir)
    }
    fun html(source: PrintableDeckSource, saved: (LocalFile) -> Unit, failed: (String) -> Unit) {
        scope.launch {
            try {
                preload(source)
                BrowserDocuments.download("presentation.html", SlideshowHtml.generate(source), "text/html;charset=utf-8")
                saved(LocalFile("presentation.html"))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { failed(failure.message ?: "HTML export failed") }
        }
    }
    fun printable(source: PrintableDeckSource, indices: IntRange): String = PrintableHtml.generate(source, false, indices)
    fun pdf(source: PrintableDeckSource, failed: (String) -> Unit) {
        val ticket = openPrintWindow()
        if (ticket == 0) { failed("Allow popups to open the print preview."); return }
        scope.launch {
            try { preload(source); printDocument(ticket, PrintableHtml.generate(source, true)) }
            catch (cancelled: CancellationException) { closePrintWindow(ticket); throw cancelled }
            catch (failure: Exception) { closePrintWindow(ticket); failed(failure.message ?: "Print preview failed") }
        }
    }
    fun images(source: PrintableDeckSource, saved: (LocalFile) -> Unit, failed: (String) -> Unit) {
        scope.launch {
            try {
                preload(source)
                val entries = source.slides.mapIndexed { index, slide ->
                    val bytes = SlideImageRenderer.renderPng(slide, source.currentTheme, source.slides.size, source.deckBaseDir)
                    yield()
                    "[${Json.string("slide-${(index + 1).toString().padStart(3, '0')}.png")},${Json.string(Base64.encode(bytes))}]"
                }.joinToString(",", "[", "]")
                downloadZip(entries); saved(LocalFile("slides.zip"))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { failed(failure.message ?: "Image export failed") }
        }
    }
    fun dispose() { scope.cancel() }
}

internal actual fun exportedImageSource(rawUrl: String, baseDir: LocalFile?): String = runCatching { SlideHtml.escape(browserImageData(rawUrl, baseDir)) }.getOrDefault("")
private fun openPrintWindow(): Int = js("""{ const w = window.open('', '_blank'); if (!w) return 0;
    window.__skaldoriaPrintWindows ||= new Map(); const id = (Date.now() % 2147483647); window.__skaldoriaPrintWindows.set(id,w); return id; }""")
private fun printDocument(ticket: Int, html: String): Unit = js("""{ const w = window.__skaldoriaPrintWindows.get(ticket);
    if (w) { w.document.open(); w.document.write(html); w.document.close(); window.__skaldoriaPrintWindows.delete(ticket); } }""")
private fun closePrintWindow(ticket: Int): Unit = js("""{ const w = window.__skaldoriaPrintWindows.get(ticket); if(w) w.close(); window.__skaldoriaPrintWindows.delete(ticket); }""")
private fun downloadZip(entries: String): Unit = js("""{ const files = JSON.parse(entries).map(([name,data]) =>
    [name,Uint8Array.from(atob(data), c=>c.charCodeAt(0))]); window.skaldoriaFiles.download('slides.zip',window.skaldoriaFiles.zipStore(files),'application/zip'); }""")
