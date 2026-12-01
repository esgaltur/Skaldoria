package com.skaldoria.browser

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.BeforeAll
import java.io.File
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * End-to-end Playwright verification of the `:skaldoria-web` Kotlin/Wasm (`wasmJs`) browser
 * application running inside headless Chromium.
 */
class WasmWebDeckBrowserTest : BrowserTestBase() {

    @kotlin.test.AfterTest
    fun captureBrowserDiagnostics() {
        page.screenshot(com.microsoft.playwright.Page.ScreenshotOptions().setPath(File("build/web-last-page.png").toPath()))
        File("build/web-last-page.txt").writeText(page.content() + "\nErrors: " + pageErrors.joinToString("\n"))
    }

    private var server: HttpServer? = null
    private var baseUrl: String = ""

    private val customMarkdownDeck = """
        # First Wasm Slide
        Hello from WebAssembly
        ---
        # Second Wasm Slide
        - Shared KMP parser
        - Shared Compose UI
        ---
        # Third Wasm Slide
        > End of deck
    """.trimIndent()

    @BeforeAll
    fun startWasmStaticServer() {
        System.getProperty("skaldoria.webBaseUrl")?.let { baseUrl = it.trimEnd('/'); return }
        val distDir = File(System.getProperty("skaldoria.webDistribution", "apps/web/build/dist/wasmJs/productionExecutable"))
        Assumptions.assumeTrue(
            distDir.isDirectory && File(distDir, "index.html").isFile,
            "Wasm distribution not built at ${distDir.absolutePath}"
        )

        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        httpServer.createContext("/") { exchange ->
            serveRequest(exchange, distDir)
        }
        httpServer.start()
        server = httpServer
        baseUrl = "http://127.0.0.1:${httpServer.address.port}"
    }

    @AfterAll
    fun stopWasmStaticServer() {
        server?.stop(0)
        server = null
    }

    private fun serveRequest(exchange: HttpExchange, distDir: File) {
        val rawPath = exchange.requestURI.path.ifBlank { "/index.html" }
        val normalizedPath = if (rawPath == "/") "/index.html" else rawPath

        if (normalizedPath == "/custom-deck.md") {
            val bytes = customMarkdownDeck.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/markdown; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            return
        }

        val canonicalRoot = distDir.canonicalFile
        val target = File(canonicalRoot, normalizedPath.removePrefix("/")).canonicalFile
        if (!target.path.startsWith(canonicalRoot.path) || !target.isFile) {
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
            return
        }

        val contentType = when (target.extension.lowercase()) {
            "html" -> "text/html; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "wasm" -> "application/wasm"
            "svg" -> "image/svg+xml"
            "css" -> "text/css; charset=utf-8"
            "json", "map" -> "application/json; charset=utf-8"
            else -> "application/octet-stream"
        }

        val bytes = target.readBytes()
        exchange.responseHeaders.add("Content-Type", contentType)
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    /** Switches tools the way a user does: through the app switcher menu, which closes on choice. */
    private fun openApp(tool: String) {
        page.locator("#app-switcher-button").click()
        page.locator("#app-switcher-menu a[data-tool='$tool']").click()
        assertTrue(page.locator("#app-switcher-menu").isHidden, "The app switcher should close once $tool is chosen")
    }

    @Test
    fun `wasm web deck boots in Chromium with branded metadata and navigates slides`() {
        page.setViewportSize(1280, 720)
        page.navigate("$baseUrl/index.html")

        page.waitForFunction("() => window.__skaldoriaDeckStatus && window.__skaldoriaDeckStatus.slideCount > 1")

        assertEquals(
            "favicon.svg",
            page.locator("link[rel='icon']").getAttribute("href"),
            "Custom brand SVG favicon should be linked"
        )
        assertEquals(
            "og-card.svg",
            page.locator("meta[property='og:image']").getAttribute("content"),
            "OpenGraph social card image should be configured"
        )
        assertTrue(
            page.evaluate("() => document.getElementById('skaldoria-boot-loader').classList.contains('loaded')") as Boolean,
            "Branded Wasm boot loader should transition to loaded once the first slide renders"
        )
        assertTrue(page.locator("canvas").count() >= 1, "Compose Wasm viewport should mount a canvas")
        assertEquals("0", page.locator("body").getAttribute("data-slide-index"))

        page.evaluate("() => window.__skaldoriaStepSlide(1)")
        page.waitForFunction("() => document.body.getAttribute('data-slide-index') === '1'")
        assertTrue(page.url().endsWith("slide=2"), "URL hash should track the active slide: ${page.url()}")

        assertTrue(pageErrors.isEmpty(), "Wasm web deck produced console/page errors: $pageErrors")
    }

    @Test
    fun `wasm web deck loads custom markdown via deck query parameter and respects slide hash`() {
        page.setViewportSize(1280, 720)
        page.navigate("$baseUrl/index.html?deck=/custom-deck.md#slide=2")

        page.waitForFunction(
            "() => window.__skaldoriaDeckStatus && " +
                "window.__skaldoriaDeckStatus.slideCount === 3 && " +
                "window.__skaldoriaDeckStatus.slideTitle === 'First Wasm Slide'"
        )

        assertEquals("3", page.locator("body").getAttribute("data-slide-count"))
        assertEquals("First Wasm Slide", page.locator("body").getAttribute("data-slide-title"))
        assertEquals("First Wasm Slide — Skaldoria", page.title())

        page.evaluate("() => { window.location.hash = '#slide=3'; }")
        page.waitForFunction("() => document.body.getAttribute('data-slide-index') === '2'")
        assertEquals("Third Wasm Slide", page.locator("body").getAttribute("data-slide-title"))
        assertEquals("Third Wasm Slide — Skaldoria", page.title())

        assertTrue(pageErrors.isEmpty(), "Wasm web deck produced console/page errors: $pageErrors")
    }

    @Test
    fun `SPA exposes every tool and retains browser drafts across navigation`() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/writer")
        page.waitForFunction("() => document.body.dataset.tool === 'writer' && window.__skaldoriaDocuments")
        page.screenshot(com.microsoft.playwright.Page.ScreenshotOptions().setPath(File("build/web-writer.png").toPath()))
        val initial = page.evaluate("() => window.__skaldoriaDocuments.writer") as String
        assertTrue(initial.contains("Welcome to Skaldoria Writer"))
        page.mouse().click(430.0, 268.0)
        page.keyboard().press("ControlOrMeta+A")
        page.keyboard().insertText("# Browser editing\n\nTyped from Chromium.")
        page.waitForFunction("() => (localStorage.getItem('skaldoria.draft.writer') || '').includes('Typed from Chromium.')")
        page.evaluate("() => { window.showSaveFilePicker = undefined; }")
        val saved = page.waitForDownload { page.mouse().click(343.0, 70.0) }
        val savedFile = File("build/web-writer-export.md")
        saved.saveAs(savedFile.toPath())
        assertTrue(savedFile.readText().contains("Typed from Chromium."))
        openApp("canvas")
        page.waitForFunction("() => document.body.dataset.tool === 'canvas' && window.__skaldoriaDocuments.canvasNodes > 0")
        page.screenshot(com.microsoft.playwright.Page.ScreenshotOptions().setPath(File("build/web-canvas.png").toPath()))
        page.mouse().dblclick(1100.0, 450.0)
        page.waitForFunction("() => JSON.parse(localStorage.getItem('skaldoria.draft.canvas') || '{}').nodes?.length > 3")
        openApp("cv")
        page.waitForFunction("() => document.body.dataset.tool === 'cv' && (localStorage.getItem('skaldoria.draft.cv') || '').length > 100")
        page.screenshot(com.microsoft.playwright.Page.ScreenshotOptions().setPath(File("build/web-cv.png").toPath()))
        openApp("writer")
        page.waitForFunction("() => document.body.dataset.tool === 'writer'")
        assertTrue((page.evaluate("() => localStorage.getItem('skaldoria.draft.writer')") as String).contains("Typed from Chromium."))
        page.reload()
        page.waitForFunction("() => document.body.dataset.tool === 'writer' && window.__skaldoriaDocuments")
        assertTrue((page.evaluate("() => window.__skaldoriaDocuments.writer") as String).contains("Typed from Chromium."))
        assertTrue(pageErrors.isEmpty(), "SPA produced errors: $pageErrors")
    }

    @Test
    fun `inspect live companion controls`() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/studio")
        page.waitForFunction("() => window.__skaldoriaDeckStatus && window.__skaldoriaSuiteAction")
        page.mouse().click(499.0, 73.0)
        page.waitForTimeout(500.0)
        page.keyboard().press("Space")
        page.waitForTimeout(300.0)
        page.screenshot(com.microsoft.playwright.Page.ScreenshotOptions().setPath(File("build/web-studio.png").toPath()))
    }

    @Test
    fun `CV downloads searchable PDF through a real Wasm worker`() {
        var workers = 0
        page.onWorker { workers++ }
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/cv")
        page.waitForFunction("() => (localStorage.getItem('skaldoria.draft.cv') || '').length > 100")
        val download = page.waitForDownload { page.mouse().click(1345.0, 72.0) }
        val exported = File("build/web-cv-export.pdf")
        download.saveAs(exported.toPath())
        org.apache.pdfbox.Loader.loadPDF(exported).use { pdf ->
            assertTrue(pdf.numberOfPages > 0)
            assertTrue(org.apache.pdfbox.text.PDFTextStripper().getText(pdf).contains("Alex Morgan"))
        }
        assertTrue(workers > 0, "The browser must start an actual Web Worker")
        assertTrue(pageErrors.isEmpty(), "PDF export produced errors: $pageErrors")
    }

    @Test
    fun `audience popup follows the presenter`() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/studio")
        page.waitForFunction("() => window.__skaldoriaDeckStatus && window.__skaldoriaSuiteAction")
        page.evaluate("() => window.__skaldoriaLoadMarkdown('# One\\n\\nHello\\n---\\n# Two\\n\\nWorld', 'two-slides.md')")
        page.waitForFunction("() => window.__skaldoriaDeckStatus.slideCount === 2")
        val popup = page.waitForPopup { page.locator("#suite-nav button").filter(com.microsoft.playwright.Locator.FilterOptions().setHasText("Audience window")).click() }
        popup.waitForFunction("() => document.body.dataset.slideIndex === '0' && document.body.dataset.slideCount === '2'")
        page.evaluate("() => window.__skaldoriaStepSlide(1)")
        popup.waitForFunction("() => document.body.dataset.slideIndex === '1' && document.body.dataset.slideTitle === 'Two'")
        popup.close()
        assertTrue(pageErrors.isEmpty(), "Audience synchronization produced errors: $pageErrors")
    }
}
