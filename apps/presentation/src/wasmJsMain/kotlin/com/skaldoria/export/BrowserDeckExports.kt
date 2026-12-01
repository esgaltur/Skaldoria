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
    /**
     * Prints through one print window: it is opened synchronously so the click still counts as a
     * user gesture, reused if it is already open, and filled once the images have loaded.
     */
    fun pdf(source: PrintableDeckSource, failed: (String) -> Unit) {
        if (!BrowserWindows.open(PRINT_WINDOW, "", "")) { failed("Allow popups to open the print preview."); return }
        scope.launch {
            try { preload(source); BrowserWindows.write(PRINT_WINDOW, PrintableHtml.generate(source, true)) }
            catch (cancelled: CancellationException) { BrowserWindows.close(PRINT_WINDOW); throw cancelled }
            catch (failure: Exception) { BrowserWindows.close(PRINT_WINDOW); failed(failure.message ?: "Print preview failed") }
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
    fun dispose() { scope.cancel(); BrowserWindows.close(PRINT_WINDOW) }
}

private const val PRINT_WINDOW = "skaldoria-print"

internal actual fun exportedImageSource(rawUrl: String, baseDir: LocalFile?): String = runCatching { SlideHtml.escape(browserImageData(rawUrl, baseDir)) }.getOrDefault("")
private fun downloadZip(entries: String): Unit = js("""{ const files = JSON.parse(entries).map(([name,data]) =>
    [name,Uint8Array.from(atob(data), c=>c.charCodeAt(0))]); window.skaldoriaFiles.download('slides.zip',window.skaldoriaFiles.zipStore(files),'application/zip'); }""")
