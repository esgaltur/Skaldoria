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
        val distDir = File("apps/web/build/dist/wasmJs/productionExecutable")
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
        assertTrue(page.url().endsWith("#slide=2"), "URL hash should track the active slide: ${page.url()}")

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
}
