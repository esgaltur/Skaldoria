@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.site

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.events.KeyboardEvent

/**
 * Drives the suite top navigation bar's app-switcher dropdown (`#app-switcher-button` /
 * `#app-switcher-menu`), replacing `app-switcher.js` in pure Kotlin/Wasm.
 */
internal class AppSwitcherController {
    private val button = document.getElementById("app-switcher-button") as HTMLElement
    private val menu = document.getElementById("app-switcher-menu") as HTMLElement
    private val currentAppLabel = document.getElementById("suite-current-app") as? HTMLElement
    private val links = menu.querySelectorAll("""[role="menuitem"]""").toHtmlElements()

    fun start() {
        button.addEventListener("click", {
            val opening = menu.hidden
            menu.hidden = !opening
            button.setAttribute("aria-expanded", opening.toString())
            if (opening) {
                val target = links.firstOrNull { it.getAttribute("aria-current") == "page" } ?: links.firstOrNull()
                target?.focus()
            }
        })

        menu.addEventListener("click", { event ->
            val target = event.target as? Element
            if (target?.closest("a") != null) close()
        })

        document.addEventListener("pointerdown", { event ->
            val target = event.target?.unsafeCast<Node>()
            if (target != null && !menu.contains(target) && !button.contains(target)) {
                close()
            }
        })

        document.addEventListener("keydown", { event ->
            if (menu.hidden) return@addEventListener
            val keyEvent = event.unsafeCast<KeyboardEvent>()
            if (keyEvent.key == "Escape") {
                event.preventDefault()
                close(restoreFocus = true)
                return@addEventListener
            }
            val step = when (keyEvent.key) {
                "ArrowRight" -> 1
                "ArrowLeft" -> -1
                "ArrowDown" -> 2
                "ArrowUp" -> -2
                else -> return@addEventListener
            }
            if (links.isEmpty()) return@addEventListener
            event.preventDefault()
            val index = links.indexOf(document.activeElement as? HTMLElement).coerceAtLeast(0)
            val next = (index + step + links.size) % links.size
            links[next].focus()
        })

        window.addEventListener("hashchange", { refresh() })
        refresh()
    }

    private fun close(restoreFocus: Boolean = false) {
        menu.hidden = true
        button.setAttribute("aria-expanded", "false")
        if (restoreFocus) button.focus()
    }

    private fun refresh() {
        val route = SuiteRoutes.activeToolFromHash(window.location.hash)
        val selected = links.firstOrNull { it.getAttribute("data-tool") == route }
        currentAppLabel?.textContent = selected?.getAttribute("data-title") ?: "Studio"
        for (link in links) {
            link.setAttribute("aria-current", if (link === selected) "page" else "false")
        }
        close()
    }
}
