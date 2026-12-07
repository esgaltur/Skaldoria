package com.skaldoria.browser

import com.microsoft.playwright.Page
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import com.microsoft.playwright.options.WaitForSelectorState
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.BeforeAll
import java.io.File
import java.net.InetSocketAddress
import java.util.regex.Pattern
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
    @Volatile private var fakeAccountMeJson: String? = null
    @Volatile private var lastLogoutContentType: String? = null
    @Volatile private var lastLogoutOrigin: String? = null
    @Volatile private var logoutCount: Int = 0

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
        val normalizedPath = if (rawPath.endsWith("/")) "${rawPath}index.html" else rawPath

        if (normalizedPath == "/api/me") {
            val payload = fakeAccountMeJson ?: """{"signedIn":false,"signInAvailable":false}"""
            val bytes = payload.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            return
        }

        if (normalizedPath == "/api/auth/logout" && exchange.requestMethod == "POST") {
            lastLogoutContentType = exchange.requestHeaders.getFirst("Content-Type")
            lastLogoutOrigin = exchange.requestHeaders.getFirst("Origin")
            logoutCount++
            fakeAccountMeJson = """{"signedIn":false,"signInAvailable":true}"""
            val bytes = """{"ok":true}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            return
        }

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
    fun `landing page loads at root without booting Wasm and launches into the suite`() {
        val requestedUrls = mutableListOf<String>()
        page.onRequest { requestedUrls += it.url() }

        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/")
        page.waitForFunction("() => document.documentElement.dataset.siteReady === 'true'")

        assertThat(page.locator("#skaldoria-landing")).isVisible()
        assertThat(page.locator("#suite-nav")).isHidden()
        assertThat(page.locator("#skaldoria-boot-loader")).isHidden()
        assertEquals("landing", page.evaluate("() => document.documentElement.dataset.view"))
        assertEquals("Skaldoria — The Realm of the Master Storyteller", page.title())

        // Visiting the landing page uses the lightweight Kotlin/Wasm DOM shell (site/skaldoria-site.js)
        // and must not fetch the heavy Compose/Skiko suite bundle.
        assertTrue(
            requestedUrls.any { it.contains("site/skaldoria-site.js") },
            "Landing page should boot the lightweight Kotlin/Wasm site shell, requested: $requestedUrls"
        )
        assertTrue(
            requestedUrls.none { it.contains("skaldoria-web.js") || it.contains("skiko") },
            "Landing page should not boot the Compose/Skiko suite eagerly, requested: $requestedUrls"
        )

        // All four tools are advertised with direct hash routes.
        for (tool in listOf("studio", "writer", "canvas", "cv")) {
            assertTrue(
                page.locator("#suite a[href='#/$tool']").count() >= 1,
                "Expected a launch card for #/$tool on the landing page"
            )
        }

        // Interactive hero preview tabs switch panels and update the open link.
        page.locator("#tab-canvas").click()
        assertThat(page.locator("#panel-canvas")).isVisible()
        assertThat(page.locator("#panel-studio")).isHidden()
        assertThat(page.locator("#lp-showcase-open")).hasAttribute("href", "#/canvas")
        assertThat(page.locator("#lp-showcase-open")).hasText("Open Canvas →")

        page.screenshot(com.microsoft.playwright.Page.ScreenshotOptions().setPath(File("build/web-landing.png").toPath()))

        // Launching a tool from the landing page switches to app mode and boots the Wasm suite.
        page.locator("#suite a[href='#/writer']").click()
        page.waitForFunction("() => document.documentElement.dataset.view === 'app' && document.body.dataset.tool === 'writer' && window.__skaldoriaDocuments")
        assertThat(page.locator("#skaldoria-landing")).isHidden()
        assertThat(page.locator("#suite-nav")).isVisible()

        // Clicking the SKALDORIA brand in the suite bar returns cleanly to the landing page.
        val scriptLoadsBeforeReturn = requestedUrls.count { it.contains("skaldoria-web.js") }
        assertEquals(1, scriptLoadsBeforeReturn, "skaldoria-web.js should load once when launching the app")
        page.locator("#suite-nav .suite-brand").click()
        page.waitForFunction("() => document.documentElement.dataset.view === 'landing'")
        assertThat(page.locator("#skaldoria-landing")).isVisible()
        assertEquals("Skaldoria — The Realm of the Master Storyteller", page.title())

        // Re-entering another tool reuses the already-booted Wasm runtime without reloading it.
        page.locator("#suite a[href='#/studio']").click()
        page.waitForFunction("() => document.documentElement.dataset.view === 'app' && document.body.dataset.tool === 'studio' && window.__skaldoriaDeckStatus")
        assertEquals(
            1,
            requestedUrls.count { it.contains("skaldoria-web.js") },
            "Re-entering the suite from the landing page should not reload skaldoria-web.js"
        )
        assertTrue(pageErrors.isEmpty(), "Landing page produced console/page errors: $pageErrors")
    }

    @Test
    fun `wasm web deck boots in Chromium with branded metadata and navigates slides`() {
        page.setViewportSize(1280, 720)
        page.navigate("$baseUrl/index.html#/studio")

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
        // Inside the Writer's 850dp text column, which is centred in the space beside the outline.
        page.mouse().click(600.0, 268.0)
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

    @Test
    fun `the presenter keeps one audience window and closes it when presenting ends`() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/studio")
        page.waitForFunction("() => window.__skaldoriaDeckStatus && window.__skaldoriaSuiteAction")
        val toggle = page.locator("#audience-button")
        fun awaitToggle(open: Boolean) =
            page.waitForFunction("() => document.getElementById('audience-button').getAttribute('aria-pressed') === '$open'")

        // The bar button toggles the window, and its label says what a click will do.
        val toggled = page.waitForPopup { toggle.click() }
        awaitToggle(true)
        assertEquals("Close audience window", toggle.textContent())
        toggled.waitForClose { toggle.click() }
        awaitToggle(false)

        // Presenting again and again opens one window each time and closes it on leaving, so
        // windows never pile up. The popup opening is the signal that the presenter view is up.
        repeat(3) { round ->
            val stage = page.waitForPopup { page.mouse().click(PRESENTER_VIEW_BUTTON_X, PRESENTER_VIEW_BUTTON_Y) }
            assertEquals(2, page.context().pages().size, "Round ${round + 1}: expected the deck and one audience window")
            stage.waitForClose { page.keyboard().press("Escape") }
            awaitToggle(false)
        }

        // A window that is already open is reused by the presenter view, and still closed on leaving.
        val stage = page.waitForPopup { toggle.click() }
        // The stage boots and draws its first slide on the presenter page's thread; publishStatus
        // fires on the broadcast callback before Compose paints FullscreenDeck, so wait for stage
        // to finish painting and settle idle before clicking Presenter View.
        stage.waitForFunction("() => document.body.dataset.slideCount")
        awaitIdle(stage)
        awaitIdle()
        var extraWindows = 0
        page.onPopup { extraWindows++ }
        page.mouse().click(PRESENTER_VIEW_BUTTON_X, PRESENTER_VIEW_BUTTON_Y)
        pressUntilClosed(stage, "Escape")
        assertEquals(0, extraWindows, "The presenter view opened a second audience window")
        awaitToggle(false)

        // A window the audience closes by hand is noticed.
        page.waitForPopup { toggle.click() }.close()
        awaitToggle(false)

        // Reloading the presenter page never leaves the window behind.
        val beforeReload = page.waitForPopup { toggle.click() }
        beforeReload.waitForClose { page.reload() }
        assertTrue(pageErrors.isEmpty(), "Audience window control produced errors: $pageErrors")
    }

    @Test
    fun `presenting from the Studio fills the window, keeps the keyboard and Escape returns to the editor`() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/studio&slide=1")
        page.waitForFunction("() => window.__skaldoriaDeckStatus && window.__skaldoriaSuiteAction")
        awaitIdle()
        page.mouse().click(PRESENT_BUTTON_X, PRESENT_BUTTON_Y)
        page.waitForFunction("() => document.body.classList.contains('presenting')")
        // The suite bar is gone and the deck takes its space instead of leaving a band.
        page.waitForFunction("""() => {
            // Compose draws into a canvas inside a shadow root below the app area.
            const find = node => {
                if (!node) return null;
                if (node.tagName === 'CANVAS') return node;
                for (const child of [...node.children, ...(node.shadowRoot ? [node.shadowRoot] : [])]) {
                    const found = find(child);
                    if (found) return found;
                }
                return null;
            };
            const surface = find(document.getElementById('skaldoria-root'));
            return surface && Math.abs(surface.getBoundingClientRect().height - innerHeight) < 2;
        }""")
        awaitIdle()
        page.keyboard().press("ArrowRight")
        page.waitForFunction("() => document.body.dataset.slideIndex === '1'")

        // Hovering and clicking the toolbar showed a tooltip that took the keyboard for good.
        page.mouse().move(TOOLBAR_NEXT_X - 20, TOOLBAR_Y - 200)
        page.mouse().move(TOOLBAR_NEXT_X, TOOLBAR_Y)
        page.waitForTimeout(400.0) // the toolbar fades in
        page.mouse().click(TOOLBAR_NEXT_X, TOOLBAR_Y)
        page.waitForFunction("() => document.body.dataset.slideIndex === '2'")
        page.waitForTimeout(TOOLBAR_TOOLTIP_WAIT)
        page.keyboard().press("ArrowRight")
        page.waitForFunction("() => document.body.dataset.slideIndex === '3'")

        // And once the toolbar has faded away under an idle pointer.
        page.mouse().move(TOOLBAR_NEXT_X, TOOLBAR_Y - 400)
        page.waitForTimeout(TOOLBAR_FADE_WAIT)
        page.screenshot(com.microsoft.playwright.Page.ScreenshotOptions().setPath(File("build/web-presenting.png").toPath()))
        page.keyboard().press("ArrowLeft")
        page.waitForFunction("() => document.body.dataset.slideIndex === '2'")
        page.keyboard().press("Escape")
        page.waitForFunction("() => !document.body.classList.contains('presenting')")
        assertTrue(pageErrors.isEmpty(), "Presenting produced errors: $pageErrors")
    }

    @Test
    fun `printing again reuses the print window and the window closes with the page`() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/studio")
        page.waitForFunction("() => window.__skaldoriaDeckStatus && window.__skaldoriaSuiteAction")

        val printWindow = page.waitForPopup { exportPdf() }
        printWindow.waitForFunction("() => document.querySelectorAll('section, .slide, img, h1').length > 0")
        printWindow.evaluate("() => { document.documentElement.dataset.firstPrint = 'yes'; }")

        var extraWindows = 0
        page.onPopup { extraWindows++ }
        exportPdf()
        // The second print rewrites the same window, which drops the first document's marker.
        printWindow.waitForFunction("() => document.documentElement.dataset.firstPrint !== 'yes' && document.querySelectorAll('section, .slide, img, h1').length > 0")
        assertEquals(0, extraWindows, "Printing again opened another window")

        printWindow.waitForClose { page.reload() }
        assertTrue(pageErrors.isEmpty(), "Print window control produced errors: $pageErrors")
    }

    @Test
    fun `suite bar shows account sign-in when available and signs out cleanly`() {
        Assumptions.assumeTrue(server != null, "Requires local test server to fake /api/me")
        page.setViewportSize(1280, 720)
        // The control is Kotlin in the suite's Wasm, so it answers once the suite has booted;
        // aria-busy turns false when the accounts service has.
        val answered = Page.WaitForSelectorOptions().setState(WaitForSelectorState.ATTACHED).setTimeout(60_000.0)
        fun open(url: String) {
            page.navigate(url)
            page.waitForSelector("#account-control[aria-busy='false']", answered)
        }
        try {
            // Where the site offers no accounts (the LAN), the bar stays clean.
            fakeAccountMeJson = """{"signedIn":false,"signInAvailable":false}"""
            open("$baseUrl/index.html?step=unavailable#/studio")
            assertThat(page.locator("#account-control")).isHidden()

            // Where it does, sign-in comes back to the very place that was open: the tool and its
            // slide, with the hash's & and = encoded so they can't end return_to early.
            fakeAccountMeJson = """{"signedIn":false,"signInAvailable":true}"""
            open("$baseUrl/index.html?step=available#/writer")
            val signIn = page.locator("#account-signin-link")
            assertThat(signIn).isVisible()
            assertThat(signIn).hasAttribute("href", "/api/auth/google?return_to=%2F%23%2Fwriter%26slide%3D1")
            page.evaluate("() => { location.hash = '#/cv' }")
            assertThat(signIn).hasAttribute("href", Pattern.compile("""^/api/auth/google\?return_to=%2F%23%2Fcv(%26slide%3D\d+)?$"""))

            // Signed in: the name and initial, a menu with the account page, and Escape closes it.
            logoutCount = 0
            lastLogoutContentType = null
            lastLogoutOrigin = null
            fakeAccountMeJson = """{"signedIn":true,"signInAvailable":true,"account":{"id":"a1","email":"ada@example.org","name":"Ada Lovelace"}}"""
            open("$baseUrl/index.html?step=signed-in#/studio")
            assertThat(page.locator("#account-menu-button")).isVisible()
            assertThat(signIn).isHidden()
            assertThat(page.locator("#account-avatar")).hasText("A")
            assertThat(page.locator("#account-name")).hasText("Ada Lovelace")

            page.locator("#account-menu-button").click()
            assertThat(page.locator("#account-menu")).isVisible()
            assertThat(page.locator("#account-menu-email")).hasText("ada@example.org")
            assertThat(page.locator("#account-page-link")).hasAttribute("href", "/account/")
            assertThat(page.locator("#account-page-link")).isFocused()
            page.keyboard().press("Escape")
            assertThat(page.locator("#account-menu")).isHidden()
            assertThat(page.locator("#account-menu-button")).isFocused()

            // Sign out posts JSON from this origin, then the bar offers sign-in again.
            page.locator("#account-menu-button").click()
            page.locator("#account-signout-button").click()
            assertThat(signIn).isVisible()
            assertEquals(1, logoutCount, "Sign out should call POST /api/auth/logout once")
            assertEquals("application/json", lastLogoutContentType, "Logout must send application/json")
            assertEquals(baseUrl, lastLogoutOrigin, "Logout must carry same-origin Origin header")
            assertTrue(pageErrors.isEmpty(), "Account bar produced console/page errors: $pageErrors")
        } finally {
            fakeAccountMeJson = null
        }
    }

    @Test
    fun markdownSyntaxGuideSwitchesBetweenPresentationsAndCvWithoutBootingWasm() {
        page.setViewportSize(1440, 960)
        val requestedUrls = mutableListOf<String>()
        page.onRequest { req -> requestedUrls += req.url() }

        page.navigate("$baseUrl/guide/")
        page.waitForFunction("() => document.documentElement.dataset.siteReady === 'true'")
        assertThat(page.locator("#guide-panel-presentations")).isVisible()
        assertThat(page.locator("#guide-panel-cv")).isHidden()
        assertThat(page.locator("[data-guide-toc='presentations']")).isVisible()
        assertThat(page.locator("[data-guide-toc='cv']")).isHidden()
        assertThat(page.locator("#guide-open-app")).hasAttribute("href", "/#/studio")
        assertTrue(
            requestedUrls.any { it.contains("site/skaldoria-site.js") },
            "Syntax guide should run via the lightweight Kotlin/Wasm site shell, got: $requestedUrls"
        )
        assertTrue(
            requestedUrls.none { it.contains("skaldoria-web.js") || it.contains("skiko") },
            "Syntax guide should not boot the Compose/Skiko suite bundle, got: $requestedUrls"
        )
        val mermaidText = page.locator("#pres-mermaid").innerText()
        assertTrue(mermaidText.contains("State diagrams"), "Guide should document State diagrams")
        assertTrue(mermaidText.contains("Class diagrams"), "Guide should document Class diagrams")
        assertTrue(mermaidText.contains("Entity-Relationship (ER) diagrams"), "Guide should document ER diagrams")
        assertTrue(!mermaidText.contains("Unsupported diagram types"), "Guide must not claim State/Class/ER are unsupported")

        page.screenshot(Page.ScreenshotOptions().setPath(File("build/web-guide.png").toPath()))

        // Switch to CV guide via tab click
        page.locator("#guide-tab-cv").click()
        assertThat(page.locator("#guide-panel-cv")).isVisible()
        assertThat(page.locator("#guide-panel-presentations")).isHidden()
        assertThat(page.locator("[data-guide-toc='cv']")).isVisible()
        assertThat(page.locator("[data-guide-toc='presentations']")).isHidden()
        assertThat(page.locator("#guide-open-app")).hasAttribute("href", "/#/cv")
        assertEquals("#cv", page.evaluate("() => location.hash"))

        page.screenshot(Page.ScreenshotOptions().setPath(File("build/web-guide-cv.png").toPath()))

        // Direct deep-link to /guide/#cv opens straight into the CV syntax reference
        page.navigate("$baseUrl/guide/#cv")
        page.waitForFunction("() => document.documentElement.dataset.siteReady === 'true'")
        assertThat(page.locator("#guide-panel-cv")).isVisible()
        assertThat(page.locator("#guide-panel-presentations")).isHidden()
        assertThat(page.locator("#guide-open-app")).hasAttribute("href", "/#/cv")

        // Deep-link to a specific CV subsection activates the CV tab automatically
        page.navigate("$baseUrl/guide/#cv-frontmatter")
        page.waitForFunction("() => document.documentElement.dataset.siteReady === 'true'")
        assertThat(page.locator("#guide-panel-cv")).isVisible()
        assertThat(page.locator("#cv-frontmatter")).isVisible()

        assertTrue(
            requestedUrls.none { it.contains("skaldoria-web.js") || it.contains("skiko") },
            "Syntax guide should remain free of Compose/Skiko suite requests: $requestedUrls"
        )
        assertTrue(pageErrors.isEmpty(), "Syntax guide produced console/page errors: $pageErrors")
    }

    @Test
    fun canvasSupportsDuplicateNudgeAndSuppressesBrowserContextMenu() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/canvas")
        page.waitForFunction("() => document.body.dataset.tool === 'canvas' && window.__skaldoriaDocuments && window.__skaldoriaDocuments.canvasNodes > 0")
        awaitIdle()

        val initialCount = (page.evaluate("() => window.__skaldoriaDocuments.canvasNodes") as Number).toInt()

        // Double-click empty canvas to create a clean node and enter Whimsical inline WYSIWYG editing immediately.
        page.mouse().dblclick(1120.0, 440.0)
        page.waitForFunction(
            "() => JSON.parse(localStorage.getItem('skaldoria.draft.canvas') || '{}').nodes?.length === ${initialCount + 1}"
        )
        page.waitForTimeout(200.0)

        // Type directly into the freshly created node without '# New Card' boilerplate, then bold via Ctrl+A + Ctrl+B.
        page.keyboard().insertText("Auth API")
        page.waitForTimeout(150.0)
        page.keyboard().press("ControlOrMeta+A")
        page.waitForTimeout(100.0)
        page.keyboard().press("ControlOrMeta+KeyB")
        page.waitForFunction(
            "() => { const nodes = JSON.parse(localStorage.getItem('skaldoria.draft.canvas') || '{}').nodes || []; " +
                "return (nodes[nodes.length - 1]?.markdown || '').includes('**Auth API**'); }"
        )
        page.screenshot(Page.ScreenshotOptions().setPath(File("build/web-canvas-inspector.png").toPath()))

        // Escape exits inline editing while keeping the card selected and rendering formatted preview.
        page.keyboard().press("Escape")
        page.waitForTimeout(200.0)
        page.screenshot(Page.ScreenshotOptions().setPath(File("build/web-canvas-after-esc.png").toPath()))

        // Ctrl+D duplicates the selected node (and selects the duplicate) immediately after Escape.
        page.keyboard().press("ControlOrMeta+KeyD")
        page.waitForFunction(
            "() => JSON.parse(localStorage.getItem('skaldoria.draft.canvas') || '{}').nodes?.length === ${initialCount + 2}"
        )

        val xBeforeNudge = (page.evaluate(
            "() => { const nodes = JSON.parse(localStorage.getItem('skaldoria.draft.canvas')).nodes; return nodes[nodes.length - 1].x; }"
        ) as Number).toDouble()

        // ArrowRight nudges the selected node by 10px in canvas coordinates.
        page.keyboard().press("ArrowRight")
        page.waitForFunction(
            "() => { const nodes = JSON.parse(localStorage.getItem('skaldoria.draft.canvas')).nodes; return Math.abs(nodes[nodes.length - 1].x - (${xBeforeNudge + 10.0})) < 0.5; }"
        )

        // Browser native contextmenu event inside the Canvas root must be prevented so Skaldoria's menu owns right-click.
        val contextMenuPrevented = page.evaluate(
            """() => {
                const root = document.getElementById('skaldoria-root');
                const evt = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, button: 2, clientX: 1120, clientY: 440 });
                root.dispatchEvent(evt);
                return evt.defaultPrevented;
            }"""
        ) as Boolean
        assertTrue(contextMenuPrevented, "Native browser contextmenu must be suppressed over the Skaldoria Canvas")

        // Real right-click on empty canvas opens the Skaldoria context menu cleanly without page errors.
        page.mouse().click(1080.0, 320.0, com.microsoft.playwright.Mouse.ClickOptions().setButton(com.microsoft.playwright.options.MouseButton.RIGHT))
        page.waitForTimeout(250.0)
        page.screenshot(Page.ScreenshotOptions().setPath(File("build/web-canvas-context-menu.png").toPath()))

        // Click "Add Diamond" (4th menu item below the click anchor) and verify a Diamond node is created.
        page.mouse().click(1150.0, 496.0)
        page.waitForFunction(
            "() => { const nodes = JSON.parse(localStorage.getItem('skaldoria.draft.canvas') || '{}').nodes || []; " +
                "return nodes.length === ${initialCount + 3} && nodes[nodes.length - 1].shape === 'Diamond'; }"
        )

        assertTrue(pageErrors.isEmpty(), "Canvas interactions produced console/page errors: $pageErrors")
    }

    @Test
    fun openAndSavePickersApplyExtensionFilters() {
        page.setViewportSize(1440, 960)
        page.navigate("$baseUrl/index.html#/studio")
        page.waitForFunction("() => document.body.dataset.tool === 'studio' && typeof window.skaldoriaFiles?.open === 'function'")
        awaitIdle()

        // Verify fallback hidden input advertises .md, .markdown, .mdpres, .mdproj, and .json
        val fallbackAccept = page.locator("#skaldoria-file-input").getAttribute("accept") ?: ""
        assertTrue(".mdpres" in fallbackAccept && ".mdproj" in fallbackAccept, "Fallback input accept missing project extensions: $fallbackAccept")

        // Intercept showOpenFilePicker & showSaveFilePicker so we can assert exact picker options without OS UI
        page.evaluate(
            """() => {
                window.__capturedOpenCalls = [];
                window.__capturedSaveCalls = [];
                window.showOpenFilePicker = async (options) => {
                    window.__capturedOpenCalls.push(options);
                    throw new DOMException('Cancelled', 'AbortError');
                };
                window.showSaveFilePicker = async (options) => {
                    window.__capturedSaveCalls.push(options);
                    throw new DOMException('Cancelled', 'AbortError');
                };
            }"""
        )

        // 1. Studio Open button -> .md, .markdown, .mdpres, .mdproj, .json
        page.mouse().click(258.0, 73.0)
        page.waitForFunction("() => window.__capturedOpenCalls.length === 1")

        // 2. Writer Open button -> .md, .markdown, .txt
        page.evaluate("() => { location.hash = '#/writer' }")
        page.waitForFunction("() => document.body.dataset.tool === 'writer'")
        awaitIdle()
        page.mouse().click(306.0, 70.0)
        page.waitForFunction("() => window.__capturedOpenCalls.length === 2")

        // 3. Canvas Open button -> .canvas, .json
        page.evaluate("() => { location.hash = '#/canvas' }")
        page.waitForFunction("() => document.body.dataset.tool === 'canvas'")
        awaitIdle()
        page.mouse().click(604.0, 80.0)
        page.waitForFunction("() => window.__capturedOpenCalls.length === 3")

        // 4. CV Open button -> .md, .markdown
        page.evaluate("() => { location.hash = '#/cv' }")
        page.waitForFunction("() => document.body.dataset.tool === 'cv' && (localStorage.getItem('skaldoria.draft.cv') || '').length > 100")
        awaitIdle()
        page.mouse().click(1060.0, 73.0)
        page.waitForFunction("() => window.__capturedOpenCalls.length === 4")

        // 5. Save picker filter verification (.md and .canvas)
        page.evaluate(
            """() => {
                window.skaldoriaFiles.save('', 'deck.md', '# Hi', () => {}, () => {});
                window.skaldoriaFiles.chooseSave('', 'board.canvas', () => {}, () => {});
            }"""
        )
        page.waitForFunction("() => window.__capturedSaveCalls.length === 2")

        val summary = page.evaluate(
            """() => JSON.stringify({
                open: window.__capturedOpenCalls,
                save: window.__capturedSaveCalls
            })"""
        ) as String

        assertTrue(summary.contains("\"Markdown & Deck Projects\""), "Studio picker missing label: $summary")
        assertTrue(summary.contains("\".md\"") && summary.contains("\".markdown\""), "Missing markdown extensions: $summary")
        assertTrue(summary.contains("\".mdpres\"") && summary.contains("\".mdproj\""), "Missing deck project extensions: $summary")
        assertTrue(summary.contains("\"Markdown & Text Documents\"") && summary.contains("\".txt\""), "Writer picker missing .txt filter: $summary")
        assertTrue(summary.contains("\"Skaldoria Canvas\"") && summary.contains("\".canvas\""), "Canvas picker missing .canvas filter: $summary")
        assertTrue(summary.contains("\"excludeAcceptAllOption\":false"), "Pickers must keep All Files fallback enabled: $summary")
        assertTrue(pageErrors.isEmpty(), "Picker filter checks produced console/page errors: $pageErrors")
    }

    /** Chooses Export → Export PDF Presentation in the Studio top bar. */
    private fun exportPdf() {
        awaitIdle()
        page.mouse().click(EXPORT_MENU_X, EXPORT_MENU_Y)
        page.waitForTimeout(400.0) // the menu animates open
        awaitIdle()
        page.mouse().click(EXPORT_PDF_ITEM_X, EXPORT_PDF_ITEM_Y)
    }

    /**
     * Waits until [target] has painted pending animation frames and the page's thread is idle. A
     * click on a button inside a tooltip while the page (or its same-thread popup) is still busy
     * is handled late enough to count as a long press, which the tooltip takes.
     */
    private fun awaitIdle(target: Page = page) {
        target.waitForFunction(
            """() => new Promise(resolve =>
                requestAnimationFrame(() =>
                    requestAnimationFrame(() =>
                        requestIdleCallback(() => resolve(true))
                    )
                )
            )"""
        )
    }

    /**
     * Presses [key] on the deck until [window] closes. Used where nothing in the page signals that
     * the presenter view is up; a key pressed before then is harmless in the editor.
     */
    private fun pressUntilClosed(window: com.microsoft.playwright.Page, key: String) {
        repeat(20) {
            if (window.isClosed) return
            page.keyboard().press(key)
            page.waitForTimeout(500.0)
        }
        assertTrue(window.isClosed, "Pressing $key never closed the window")
    }

    private companion object {
        /** "Presenter View" in the Studio top bar at a 1440×960 viewport. */
        const val PRESENTER_VIEW_BUTTON_X = 1257.0
        const val PRESENTER_VIEW_BUTTON_Y = 73.0
        /** "Present" in the Studio top bar at 1440×960. */
        const val PRESENT_BUTTON_X = 1376.0
        const val PRESENT_BUTTON_Y = 73.0
        /** "Next slide" on the presenting toolbar at 1440×960, and long enough for the toolbar to fade. */
        const val TOOLBAR_NEXT_X = 545.0
        const val TOOLBAR_Y = 914.0
        const val TOOLBAR_FADE_WAIT = 3500.0
        /** Long enough for a hovered toolbar button's tooltip to appear. */
        const val TOOLBAR_TOOLTIP_WAIT = 1500.0
        /** "Export" in the Studio top bar, and its "Export PDF Presentation" entry, at 1440×960. */
        const val EXPORT_MENU_X = 567.0
        const val EXPORT_MENU_Y = 73.0
        const val EXPORT_PDF_ITEM_X = 640.0
        const val EXPORT_PDF_ITEM_Y = 172.0
    }
}
