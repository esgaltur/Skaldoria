package com.skaldoria.site

import com.skaldoria.accounts.AccountsClient
import com.skaldoria.accounts.FetchTransport
import kotlinx.browser.document
import kotlinx.coroutines.MainScope

/**
 * Entry point for Skaldoria's lightweight Kotlin/Wasm DOM shell (`site/skaldoria-site.js`).
 *
 * Detects which static HTML page is loaded (`/` landing + suite shell or `/guide/` syntax guide)
 * and wires only the active page controllers without loading the Compose/Skiko suite runtime.
 */
fun main() {
    if (document.getElementById("app-switcher-button") != null &&
        document.getElementById("app-switcher-menu") != null
    ) {
        AppSwitcherController().start()
    }

    if (document.getElementById("skaldoria-landing") != null) {
        LandingController(AccountsClient(FetchTransport), MainScope()).start()
    }

    if (document.getElementById("guide-tabs") != null) {
        GuideController().start()
    }

    document.documentElement?.setAttribute("data-site-ready", "true")
}
