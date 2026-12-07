@file:OptIn(ExperimentalWasmJsInterop::class)
package com.skaldoria.web

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class SuiteTool(val path: String) { Studio("studio"), Writer("writer"), Canvas("canvas"), Cv("cv") }

/** Hash routing works on static hosts without server-side route rewrites. */
class BrowserRouting {
    var tool by mutableStateOf(parseTool(locationHash()) ?: SuiteTool.Studio)
        private set
    fun install() = installRouting { hash -> parseTool(hash)?.let { tool = it } }
    fun dispose() = uninstallRouting()
    fun navigate(tool: SuiteTool) = navigateRoute(tool.path)
    private fun parseTool(hash: String): SuiteTool? = SuiteTool.entries.firstOrNull {
        hash.removePrefix("#/").substringBefore('&').substringBefore('/') == it.path
    }
}

internal fun locationHash(): String = js("window.location.hash || ''")
internal fun queryValue(name: String): String = js("new URLSearchParams(window.location.search).get(name) || ''")
internal fun updateSlideHash(index: Int): Unit = js("""{
    if (document.documentElement.dataset.view !== 'app') return;
    const hash = window.location.hash || '#/studio';
    const route = hash.startsWith('#/') ? hash.split('&')[0] : '#/studio';
    history.replaceState(null,'',route + '&slide=' + (index+1));
}""")
private fun navigateRoute(path: String): Unit = js("{ window.location.hash = '#/' + path; }")
private fun installRouting(changed: (String) -> Unit): Unit = js("""{
    window.__skaldoriaRouteChanged = () => changed(window.location.hash);
    window.addEventListener('hashchange',window.__skaldoriaRouteChanged);
}""")
private fun uninstallRouting(): Unit = js("window.removeEventListener('hashchange',window.__skaldoriaRouteChanged)")
/**
 * Marks the active tool and hides the suite bar while presenting. The app area then changes height
 * through CSS alone, which Compose does not notice, so a resize is announced; otherwise the deck
 * kept its old height and left a dark band where the bar had been.
 */
internal fun routeChrome(tool: String, hidden: Boolean): Unit = js("""{
    document.body.setAttribute('data-tool',tool);
    if (document.body.classList.contains('presenting') !== hidden) {
      document.body.classList.toggle('presenting',hidden);
      window.dispatchEvent(new Event('resize'));
    }
    document.querySelectorAll('#suite-nav a').forEach(a => a.setAttribute('aria-current',a.dataset.tool===tool ? 'page' : 'false'));
    document.getElementById('skaldoria-boot-loader')?.classList.add('loaded');
}""")

