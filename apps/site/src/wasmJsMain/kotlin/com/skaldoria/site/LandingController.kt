@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.site

import com.skaldoria.accounts.AccountsClient
import com.skaldoria.accounts.ApiResult
import com.skaldoria.accounts.initialOf
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLScriptElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent

/**
 * Drives the Skaldoria landing page (`/`), interactive hero showcase tabs, header account pill
 * (backed by typed [AccountsClient]), and lazy injection of `skaldoria-web.js` when a visitor
 * enters one of the Compose/Wasm suite tools (`#/studio`, `#/writer`, `#/canvas`, `#/cv`).
 */
internal class LandingController(
    private val accountsClient: AccountsClient,
    private val scope: CoroutineScope,
) {
    private var appBootRequested = false
    private var accountChecked = false

    fun start() {
        setupShowcaseTabs()
        window.addEventListener("hashchange", { applyView() })
        applyView()
    }

    private fun applyView() {
        val isApp = SuiteRoutes.isAppLocation(window.location.hash, window.location.search)
        val mode = if (isApp) "app" else "landing"
        document.documentElement?.setAttribute("data-view", mode)

        if (isApp) {
            ensureAppLoaded()
            val slideTitle = deckSlideTitle()
            if (slideTitle != null) {
                document.title = if (slideTitle.isNotEmpty()) "$slideTitle — Skaldoria" else "Skaldoria"
            }
        } else {
            document.title = LANDING_TITLE
            val root = document.getElementById("skaldoria-root")
            val active = document.activeElement as? HTMLElement
            if (root != null && active != null && root.contains(active)) {
                active.blur()
            }
            loadLandingAccount()
        }
    }

    private fun ensureAppLoaded() {
        if (appBootRequested) {
            window.requestAnimationFrame { window.dispatchEvent(Event("resize")) }
            return
        }
        appBootRequested = true
        val script = document.createElement("script") as HTMLScriptElement
        script.src = "skaldoria-web.js"
        document.body?.appendChild(script)
    }

    private fun loadLandingAccount() {
        if (accountChecked) return
        accountChecked = true

        val control = document.getElementById("lp-account-control") as? HTMLElement ?: return
        val signInLink = document.getElementById("lp-account-signin") as? HTMLElement ?: return
        val userLink = document.getElementById("lp-account-user") as? HTMLElement ?: return
        val avatar = document.getElementById("lp-account-avatar") as? HTMLElement ?: return
        val nameEl = document.getElementById("lp-account-name") as? HTMLElement ?: return

        scope.launch {
            val result = accountsClient.me()
            if (result !is ApiResult.Success) return@launch
            val me = result.value
            val account = me.account
            if (account != null) {
                val displayName = account.displayName
                avatar.textContent = initialOf(displayName)
                nameEl.textContent = displayName
                signInLink.hidden = true
                userLink.hidden = false
                control.hidden = false
            } else if (me.signInAvailable) {
                signInLink.hidden = false
                userLink.hidden = true
                control.hidden = false
            }
        }
    }

    private fun setupShowcaseTabs() {
        val tablist = document.getElementById("lp-showcase-tabs") as? HTMLElement ?: return
        val openLink = document.getElementById("lp-showcase-open") as? HTMLAnchorElement
        val tabs = tablist.querySelectorAll("""[role="tab"]""").toHtmlElements()
        val panels = document.querySelectorAll("""#skaldoria-landing [role="tabpanel"]""").toHtmlElements()
        if (tabs.isEmpty()) return

        fun activate(tab: HTMLElement, focusTab: Boolean = false) {
            val tool = tab.getAttribute("data-preview").orEmpty()
            val title = tab.getAttribute("data-title") ?: "Studio"
            for (item in tabs) {
                val selected = item === tab
                item.setAttribute("aria-selected", selected.toString())
                item.tabIndex = if (selected) 0 else -1
            }
            for (panel in panels) {
                panel.hidden = panel.getAttribute("data-panel") != tool
            }
            if (openLink != null && tool.isNotEmpty()) {
                openLink.href = "#/$tool"
                openLink.textContent = "Open $title →"
            }
            if (focusTab) tab.focus()
        }

        for (tab in tabs) {
            tab.addEventListener("click", { activate(tab) })
        }

        tablist.addEventListener("keydown", { event ->
            val keyEvent = event.unsafeCast<KeyboardEvent>()
            val active = document.activeElement as? HTMLElement ?: return@addEventListener
            val index = tabs.indexOf(active)
            if (index == -1) return@addEventListener
            val next = when (keyEvent.key) {
                "ArrowRight" -> (index + 1) % tabs.size
                "ArrowLeft" -> (index - 1 + tabs.size) % tabs.size
                "Home" -> 0
                "End" -> tabs.lastIndex
                else -> return@addEventListener
            }
            event.preventDefault()
            activate(tabs[next], focusTab = true)
        })
    }

    private companion object {
        const val LANDING_TITLE = "Skaldoria — The Realm of the Master Storyteller"
    }
}

private fun deckSlideTitle(): String? =
    js("window.__skaldoriaDeckStatus ? (window.__skaldoriaDeckStatus.slideTitle || '') : null")
