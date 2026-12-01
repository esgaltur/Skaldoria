@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.core.ports

import com.skaldoria.core.json.Json
import com.skaldoria.core.models.DeckProject
import com.skaldoria.platform.*
import com.skaldoria.project.DeckProjectManager
import com.skaldoria.export.BrowserDeckExports
import com.skaldoria.remote.BrowserCompanion
import com.skaldoria.remote.DeckControl

actual object DefaultProjectRepository : ProjectRepository {
    override fun isProjectDirectory(dir: LocalFile) = DeckProjectManager.isProjectDirectory(dir)
    override fun readManifestProject(file: LocalFile) = DeckProjectManager.readManifestProject(file)
    override fun loadProjectFromDirectory(dir: LocalFile) = DeckProjectManager.loadProjectFromDirectory(dir)
    override fun loadProjectFromManifest(file: LocalFile) = DeckProjectManager.loadProjectFromManifest(file)
    override fun saveProject(project: DeckProject) {
        DeckProjectManager.saveProject(project)
        val entries = BrowserFiles.paths.filter { it.startsWith(project.rootDir + "/") }.map { path ->
            "{\"path\":${Json.string(path.removePrefix(project.rootDir + "/"))},\"text\":${Json.string(LocalFile(path).readText())}}"
        }.joinToString(",", "[", "]")
        persistProject(project.rootDir, entries, {}, ::browserFailure)
    }
    override fun addNewSlideFile(project: DeckProject, title: String) {
        DeckProjectManager.addNewSlideFile(project, title)
        saveProject(project)
    }
}

private fun persistProject(root: String, entries: String, saved: () -> Unit, failed: (String) -> Unit): Unit =
    js("window.skaldoriaFiles.saveProject(root, entries, saved, failed)")

actual object DefaultFileDialogs : FileDialogs {
    override fun openFileOrProject(onChosen: (LocalFile) -> Unit) =
        BrowserDocuments.open(".md,.markdown,.mdpres,.json", { file, _ -> onChosen(file) }, ::browserFailure)
    override fun saveMarkdownFile(currentPath: String?, content: String, onSaved: (String) -> Unit) =
        BrowserDocuments.save(currentPath, currentPath?.substringAfterLast('/') ?: "presentation.md", content,
            { onSaved(it.absolutePath) }, ::browserFailure)
    override fun saveAsMarkdownFile(content: String, onSaved: (String) -> Unit) = saveMarkdownFile(null, content, onSaved)
}

actual object DefaultPreferencesRepository : PreferencesRepository {
    override fun loadUiPreferences(): UiPreferences {
        val data = Json.parseObject(BrowserDocuments.preference("studio.preferences"))
        return UiPreferences(data?.string("theme") ?: "nord-dark", data?.number("font")?.toIntOrNull() ?: 14,
            data?.string("hud"), data?.string("transition") ?: "fade")
    }
    override fun saveUiPreferences(preferences: UiPreferences) = BrowserDocuments.preference("studio.preferences",
        "{\"theme\":${Json.string(preferences.themeId)},\"font\":${preferences.editorFontSize}," +
            "\"hud\":${Json.string(preferences.hudVisibility.orEmpty())},\"transition\":${Json.string(preferences.transition)}}")
    override fun saveDraft(content: String) = BrowserDocuments.autosave("studio", content)
    override fun loadDraft(): String? = BrowserDocuments.draft("studio")
    override fun clearDraft() = BrowserDocuments.autosave("studio", "")
    override fun addRecentProject(path: String, title: String, slideCount: Int) = BrowserDocuments.preference("studio.recent",
        "{\"path\":${Json.string(path)},\"title\":${Json.string(title)},\"slides\":$slideCount}")
}

actual object DefaultCompanionServer : CompanionServerPort {
    override fun start(deck: DeckControl, preferredPort: Int): String = BrowserCompanion.start(deck)
    override fun start(deck: DeckControl, preferredPort: Int, onStarted: (String) -> Unit, onFailed: (String) -> Unit) {
        BrowserCompanion.start(deck, onStarted, onFailed)
    }
    override fun stop() = BrowserCompanion.stop()
}

actual object DefaultHtmlDeckExporter : HtmlDeckExporter {
    override fun export(source: PrintableDeckSource, onExportCompleted: (LocalFile) -> Unit, onFailed: (String) -> Unit) =
        BrowserDeckExports.html(source, onExportCompleted, onFailed)
}

actual object DefaultPrintableHtmlRenderer : PrintableHtmlRenderer {
    override fun render(source: PrintableDeckSource, slideIndices: IntRange): String =
        BrowserDeckExports.printable(source, slideIndices)
}
