package com.skaldoria.browser

import com.microsoft.playwright.Locator
import com.microsoft.playwright.Route
import com.microsoft.playwright.assertions.LocatorAssertions
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import org.junit.jupiter.api.Assumptions
import java.io.File
import java.net.URI
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The account page (apps/account, shipped by the suite at /account/) in Chromium: its HTML and
 * the Kotlin/Wasm that drives it come from the built suite, and only `/api/` is faked, with the
 * replies services/accounts sends (its own tests pin the same shapes).
 */
class AccountPageBrowserTest : BrowserTestBase() {

    private val distribution =
        File(System.getProperty("skaldoria.webDistribution", "apps/web/build/dist/wasmJs/productionExecutable"))
    private lateinit var api: FakeAccountsApi

    @BeforeTest
    fun serveTheSuite() {
        Assumptions.assumeTrue(
            File(distribution, "account/index.html").isFile,
            "The suite's distribution, with the account page, is not built at ${distribution.absolutePath}",
        )
        api = FakeAccountsApi()
        page.route("$SITE/**") { route -> serve(route) }
    }

    private fun serve(route: Route) {
        val path = URI(route.request().url()).path
        if (path.startsWith("/api/")) return api.answer(route, path)
        val root = distribution.canonicalFile
        val file = File(root, (if (path.endsWith("/")) path + "index.html" else path).removePrefix("/")).canonicalFile
        if (!file.path.startsWith(root.path) || !file.isFile) return route.fulfill(Route.FulfillOptions().setStatus(404))
        val type = when (file.extension) {
            "html" -> "text/html; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "wasm" -> "application/wasm"
            "svg" -> "image/svg+xml"
            else -> "application/octet-stream"
        }
        route.fulfill(Route.FulfillOptions().setStatus(200).setContentType(type).setBodyBytes(file.readBytes()))
    }

    /** Opens the page, waits for its Kotlin to have loaded the account, and checks it showed
     *  [section] without reporting an error. */
    private fun openAccountPage(section: String) {
        page.navigate("$SITE/account/")
        assertThat(page.locator("#account-loading")).isHidden(LocatorAssertions.IsHiddenOptions().setTimeout(30_000.0))
        assertEquals("", page.locator("#account-error").textContent(), "The page reported an error")
        assertThat(page.locator("#$section")).isVisible()
    }

    private val devices: Locator get() = page.locator("#device-list li")

    @Test
    fun `the page shows who you are and each signed-in device`() {
        openAccountPage("signed-in")

        assertThat(page.locator("#profile-name")).hasText("Ada Lovelace")
        assertThat(page.locator("#profile-email")).hasText("ada@example.org")
        assertThat(page.locator("#profile-avatar")).hasText("A")
        assertThat(page.locator("#profile-since")).containsText("Member since ")
        assertThat(page.locator("#profile-since")).containsText("2026")
        assertThat(devices).hasCount(3)
        assertThat(devices.nth(0)).containsText("This device")
        assertThat(devices.nth(0).locator("button")).hasCount(0)
        assertThat(devices.nth(1)).containsText("Another device")
        assertThat(devices.nth(1).locator("button")).hasText("Sign out")
        assertThat(page.locator("#end-other-sessions")).isVisible()
        assertThat(page.locator("#export-link")).hasAttribute("href", "/api/account/export")
        assertThat(page.locator("#delete-email")).hasText("ada@example.org")
        assertThat(page.locator("#delete-account")).isDisabled()
        assertTrue(pageErrors.isEmpty(), "The page reported errors: $pageErrors")
    }

    @Test
    fun `one device, then all the others, can be signed out`() {
        openAccountPage("signed-in")

        devices.nth(1).locator("button").click()
        assertThat(devices).hasCount(2)
        assertEquals(
            Change("/api/account/sessions/end", """{"handle":"bbbbbbbbbbbbbbbb"}""", "application/json", SITE),
            api.changes.single(),
        )

        page.locator("#end-other-sessions").click()
        assertThat(devices).hasCount(1)
        assertThat(devices.nth(0)).containsText("This device")
        assertThat(page.locator("#end-other-sessions")).isHidden()
        assertEquals("/api/account/sessions/end-others" to "{}", api.changes.last().let { it.path to it.body })
    }

    @Test
    fun `deleting the account needs its email typed`() {
        openAccountPage("signed-in")
        val confirm = page.locator("#delete-confirm")
        val delete = page.locator("#delete-account")

        confirm.fill("bob@example.org")
        assertThat(delete).isDisabled()
        confirm.fill("  ADA@example.org ")
        assertThat(delete).isEnabled()
        delete.click()

        assertThat(page.locator("#deleted")).isVisible()
        assertThat(page.locator("#signed-in")).isHidden()
        assertEquals("""{"email":"ADA@example.org"}""", api.changes.single().body, "trimmed, as typed")
        assertTrue(api.deleted)
    }

    @Test
    fun `signed out it offers sign-in, and on a site without accounts it says where they are`() {
        api.signedIn = false
        openAccountPage("signed-out")
        assertThat(page.locator("#signed-out-signin")).isVisible()
        assertThat(page.locator("#signed-out-signin")).hasAttribute("href", "/api/auth/google?return_to=%2Faccount%2F")
        assertThat(page.locator("#signed-out-text")).hasText("Sign in to see your account.")

        api.signInAvailable = false
        openAccountPage("signed-out")
        assertThat(page.locator("#signed-out-signin")).isHidden()
        assertThat(page.locator("#signed-out-text")).containsText("Accounts are available on skaldoria.app")
    }

    @Test
    fun `a refused change is reported, and a name is shown as text, never as HTML`() {
        api.name = "<img src=x onerror=alert(1)>"
        openAccountPage("signed-in")
        assertThat(page.locator("#profile-name")).hasText("<img src=x onerror=alert(1)>")
        assertThat(page.locator("#profile-name img")).hasCount(0)

        api.failNextChange = 500
        page.locator("#end-other-sessions").click()
        assertThat(page.locator("#account-error")).hasText(
            "Could not sign the other devices out. The accounts database failed.",
        )
        assertThat(devices).hasCount(3)
        assertTrue(dialogs.isEmpty(), "A name ran as script: $dialogs")
    }

    private data class Change(val path: String, val body: String?, val contentType: String?, val origin: String?)

    /** The accounts API as services/accounts answers it, for one account with three devices. */
    private class FakeAccountsApi {
        var signedIn = true
        var signInAvailable = true
        var name = "Ada Lovelace"
        var failNextChange: Int? = null
        var deleted = false
        val changes = mutableListOf<Change>()
        private val email = "ada@example.org"
        private val devices = mutableListOf(
            Device("aaaaaaaaaaaaaaaa", current = true, lastUsedAt = 1_796_458_150_000),
            Device("bbbbbbbbbbbbbbbb", current = false, lastUsedAt = 1_796_400_000_000),
            Device("cccccccccccccccc", current = false, lastUsedAt = 1_796_300_000_000),
        )

        private data class Device(val handle: String, val current: Boolean, val lastUsedAt: Long)

        fun answer(route: Route, path: String) {
            val request = route.request()
            if (request.method() == "POST") {
                changes += Change(path, request.postData(), request.headerValue("content-type"), request.headerValue("origin"))
                failNextChange?.let { status ->
                    failNextChange = null
                    return route.json(status, """{"error":"The accounts database failed"}""")
                }
            }
            when (path) {
                "/api/me" -> route.json(
                    200,
                    if (signedIn) """{"signedIn":true,"signInAvailable":true,"account":{"id":"a1","email":"$email","name":"${quoted(name)}"}}"""
                    else """{"signedIn":false,"signInAvailable":$signInAvailable}""",
                )
                "/api/account" -> when {
                    signedIn -> route.json(200, overview())
                    signInAvailable -> route.json(401, """{"error":"Sign in first"}""")
                    else -> route.json(404, """{"error":"Accounts are not available on this host"}""")
                }
                "/api/account/sessions/end" -> {
                    val ended = devices.firstOrNull { !it.current && request.postData() == """{"handle":"${it.handle}"}""" }
                    if (ended == null) route.json(410, """{"error":"That device is already signed out"}""")
                    else {
                        devices.remove(ended)
                        route.json(200, """{"ok":true}""")
                    }
                }
                "/api/account/sessions/end-others" -> {
                    val ended = devices.count { !it.current }
                    devices.removeAll { !it.current }
                    route.json(200, """{"ended":$ended}""")
                }
                "/api/account/delete" ->
                    if (request.postData()?.lowercase() == """{"email":"$email"}""") {
                        deleted = true
                        signedIn = false
                        route.json(200, """{"ok":true}""")
                    } else route.json(400, """{"error":"Type your account's email to confirm"}""")
                else -> route.json(404, """{"error":"Not found"}""")
            }
        }

        private fun overview(): String = devices.joinToString(
            prefix = """{"account":{"email":"$email","name":"${quoted(name)}","createdAt":1796458150000},"sessions":[""",
            postfix = "]}",
        ) { """{"handle":"${it.handle}","createdAt":1796000000000,"lastUsedAt":${it.lastUsedAt},"current":${it.current}}""" }

        private fun quoted(text: String) = text.replace("\\", "\\\\").replace("\"", "\\\"")

        private fun Route.json(status: Int, body: String) =
            fulfill(Route.FulfillOptions().setStatus(status).setContentType("application/json").setBody(body))
    }

    private companion object {
        /** A name no resolver knows: every request is answered here, never by the network. */
        const val SITE = "http://skaldoria.test"
    }
}
