@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.platform

/**
 * Every window the browser suite opens, each kept under a name.
 *
 * Opening a name whose window is still open brings that window to the front instead of creating
 * another, so presenting, printing or exporting again never piles up windows. Every window closes
 * when the page that opened it goes away for good (a reload, navigation or closing the tab), so
 * none is ever left behind.
 */
object BrowserWindows {
    /**
     * Opens [url] in the window called [name], or brings that window to the front if it is open.
     * [closedByUser] runs when the window is closed outside the suite, for example by hand; it does
     * not run for [close]. Returns false when the browser blocks the popup.
     */
    fun open(name: String, url: String, features: String, closedByUser: () -> Unit = {}): Boolean =
        openWindow(name, url, features, closedByUser)

    /** Replaces the document in the window called [name]. Does nothing if that window was closed meanwhile. */
    fun write(name: String, html: String) = writeWindow(name, html)

    /** Closes the window called [name], if it is open. */
    fun close(name: String) = closeWindow(name)
}

private fun openWindow(name: String, url: String, features: String, closedByUser: () -> Unit): Boolean = js("""{
    const windows = window.__skaldoriaWindows || (window.__skaldoriaWindows = new Map());
    if (!window.__skaldoriaCloseWindowsWithPage) {
      window.__skaldoriaCloseWindowsWithPage = () => {
        for (const entry of windows.values()) { clearInterval(entry.watch); if (!entry.handle.closed) entry.handle.close(); }
        windows.clear();
      };
      addEventListener('pagehide', window.__skaldoriaCloseWindowsWithPage);
    }
    const existing = windows.get(name);
    if (existing && !existing.handle.closed) { existing.handle.focus(); return true; }
    const handle = window.open(url, name, features);
    if (!handle) return false;
    const entry = { handle: handle, watch: 0 };
    entry.watch = setInterval(() => {
      if (!handle.closed) return;
      clearInterval(entry.watch);
      if (windows.get(name) === entry) windows.delete(name);
      closedByUser();
    }, 500);
    windows.set(name, entry);
    return true;
}""")

private fun writeWindow(name: String, html: String): Unit = js("""{
    const entry = window.__skaldoriaWindows && window.__skaldoriaWindows.get(name);
    if (!entry || entry.handle.closed) return;
    const doc = entry.handle.document; doc.open(); doc.write(html); doc.close();
}""")

private fun closeWindow(name: String): Unit = js("""{
    const windows = window.__skaldoriaWindows; const entry = windows && windows.get(name);
    if (!entry) return;
    clearInterval(entry.watch); windows.delete(name);
    if (!entry.handle.closed) entry.handle.close();
}""")
