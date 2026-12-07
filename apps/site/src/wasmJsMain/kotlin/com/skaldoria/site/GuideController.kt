@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.site

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent

/**
 * Drives the Skaldoria Markdown Syntax Guide (`/guide/`), replacing `guide.js` in pure Kotlin/Wasm:
 * - Presentations / CV tab switching and keyboard navigation
 * - Deep-link hash routing (`#presentations`, `#cv`, `#pres-*`, `#cv-*`)
 * - Code snippet `Copy` buttons with clipboard API + fallback
 * - Scroll-spy active link highlighting in the sidebar table of contents
 */
internal class GuideController {
    private val tablist = document.getElementById("guide-tabs") as HTMLElement
    private val tabs = tablist.querySelectorAll("""[role="tab"]""").toHtmlElements()
    private val panels = document.querySelectorAll("[data-guide-panel]").toHtmlElements()
    private val tocs = document.querySelectorAll("[data-guide-toc]").toHtmlElements()
    private val openAppBtn = document.getElementById("guide-open-app") as? HTMLAnchorElement

    fun start() {
        setupCopyButtons()

        for (tab in tabs) {
            tab.addEventListener("click", {
                val guide = tab.getAttribute("data-guide") ?: GUIDE_PRESENTATIONS
                activateGuide(guide, updateHash = true)
            })
        }

        tablist.addEventListener("keydown", { event ->
            val keyEvent = event.unsafeCast<KeyboardEvent>()
            val index = tabs.indexOf(document.activeElement as? HTMLElement)
            if (index == -1) return@addEventListener
            val next = when (keyEvent.key) {
                "ArrowRight" -> (index + 1) % tabs.size
                "ArrowLeft" -> (index - 1 + tabs.size) % tabs.size
                "Home" -> 0
                "End" -> tabs.lastIndex
                else -> return@addEventListener
            }
            event.preventDefault()
            val nextGuide = tabs[next].getAttribute("data-guide") ?: GUIDE_PRESENTATIONS
            activateGuide(nextGuide, updateHash = true, focusTab = true)
        })

        window.addEventListener("hashchange", { syncFromLocation() })
        addPassiveScrollListener { updateActiveTocLink() }
        syncFromLocation()
    }

    private fun syncFromLocation() {
        val (guide, targetId) = resolveGuideFromHash(window.location.hash)
        activateGuide(guide, targetId = targetId)
    }

    private fun resolveGuideFromHash(hash: String): Pair<String, String> {
        val clean = hash.removePrefix("#").lowercase()
        if (clean.isEmpty()) return GUIDE_PRESENTATIONS to ""
        if (clean == GUIDE_CV || clean.startsWith("cv-")) {
            return GUIDE_CV to if (clean == GUIDE_CV) "" else clean
        }
        if (clean == GUIDE_PRESENTATIONS || clean == "studio" || clean.startsWith("pres-")) {
            return GUIDE_PRESENTATIONS to if (clean == GUIDE_PRESENTATIONS || clean == "studio") "" else clean
        }
        val target = document.getElementById(clean)
        val parentPanel = target?.closest("[data-guide-panel]") as? HTMLElement
        val panelGuide = parentPanel?.getAttribute("data-guide-panel")
        if (!panelGuide.isNullOrEmpty()) {
            return panelGuide to clean
        }
        return GUIDE_PRESENTATIONS to ""
    }

    private fun activateGuide(
        guide: String,
        updateHash: Boolean = false,
        focusTab: Boolean = false,
        targetId: String = "",
    ) {
        for (tab in tabs) {
            val selected = tab.getAttribute("data-guide") == guide
            tab.setAttribute("aria-selected", selected.toString())
            tab.tabIndex = if (selected) 0 else -1
            if (selected && focusTab) tab.focus()
        }

        for (panel in panels) {
            panel.hidden = panel.getAttribute("data-guide-panel") != guide
        }

        for (toc in tocs) {
            toc.hidden = toc.getAttribute("data-guide-toc") != guide
        }

        val cta = APP_CTA[guide]
        if (openAppBtn != null && cta != null) {
            openAppBtn.href = cta.first
            openAppBtn.textContent = cta.second
        }

        if (updateHash) {
            window.history.replaceState(null, "", "#$guide")
        }

        if (targetId.isNotEmpty()) {
            val target = document.getElementById(targetId) as? HTMLElement
            if (target != null) scrollElementToStart(target)
        }

        updateActiveTocLink()
    }

    private fun setupCopyButtons() {
        val blocks = document.querySelectorAll(".g-code-block").toHtmlElements()
        for (block in blocks) {
            val button = block.querySelector(".g-copy-btn") as? HTMLButtonElement ?: continue
            val code = block.querySelector("pre code") as? HTMLElement ?: continue
            var timerId: Int? = null

            button.addEventListener("click", {
                val text = code.textContent.orEmpty()
                copyToClipboard(
                    text = text,
                    onSuccess = {
                        button.textContent = "Copied"
                        button.classList.add("copied")
                        timerId?.let { window.clearTimeout(it) }
                        timerId = window.setTimeout({
                            button.textContent = "Copy"
                            button.classList.remove("copied")
                            null
                        }, COPY_FEEDBACK_MILLIS)
                    },
                    onFailure = {
                        button.textContent = "Failed"
                        timerId?.let { window.clearTimeout(it) }
                        timerId = window.setTimeout({
                            button.textContent = "Copy"
                            null
                        }, COPY_FEEDBACK_MILLIS)
                    },
                )
            })
        }
    }

    private fun updateActiveTocLink() {
        val visibleToc = tocs.firstOrNull { !it.hidden } ?: return
        val links = visibleToc.querySelectorAll("""a[href^="#"]""").toHtmlElements()
        var current = links.firstOrNull()
        for (link in links) {
            val id = link.getAttribute("href").orEmpty().removePrefix("#")
            val section = document.getElementById(id)
            if (section != null && section.getBoundingClientRect().top <= TOC_ACTIVE_OFFSET_PX) {
                current = link
            }
        }
        for (link in links) {
            link.classList.toggle("active", link === current)
        }
    }

    private companion object {
        const val GUIDE_PRESENTATIONS = "presentations"
        const val GUIDE_CV = "cv"
        const val COPY_FEEDBACK_MILLIS = 1600
        const val TOC_ACTIVE_OFFSET_PX = 130.0
        val APP_CTA = mapOf(
            GUIDE_PRESENTATIONS to ("/#/studio" to "Open Studio →"),
            GUIDE_CV to ("/#/cv" to "Open CV →"),
        )
    }
}

private fun scrollElementToStart(element: HTMLElement): Unit =
    js("element.scrollIntoView({ block: 'start' })")

private fun addPassiveScrollListener(handler: () -> Unit): Unit =
    js("window.addEventListener('scroll', handler, { passive: true })")

private fun copyToClipboard(text: String, onSuccess: () -> Unit, onFailure: () -> Unit): Unit =
    js(
        """
        {
            if (navigator.clipboard && navigator.clipboard.writeText) {
                navigator.clipboard.writeText(text).then(onSuccess, onFailure);
            } else {
                const field = document.createElement('textarea');
                field.value = text;
                field.style.cssText = 'position:fixed;left:-9999px';
                document.body.appendChild(field);
                field.select();
                try {
                    if (document.execCommand('copy')) onSuccess(); else onFailure();
                } catch (e) {
                    onFailure();
                } finally {
                    field.remove();
                }
            }
        }
        """
    )
