@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.platform

import kotlin.io.encoding.Base64

/** Browser operations complete only after their asynchronous file operation has succeeded. */
object BrowserDocuments {
    fun copy(text: String, onCopied: () -> Unit, onError: (String) -> Unit): Unit = copyToClipboard(text, onCopied, onError)
    fun open(filter: FileTypeFilter, onOpened: (LocalFile, String) -> Unit, onError: (String) -> Unit) {
        pickFile(filter.browserAccept(), filter.description, { path, text -> onOpened(BrowserFiles.import(path, text), text) }, onError)
    }
    fun openProject(onOpened: (LocalFile) -> Unit, onError: (String) -> Unit) {
        pickProject({ path, text -> BrowserFiles.import(path, text) }, { path -> onOpened(LocalFile(path)) }, onError)
    }
    fun save(path: String?, name: String, text: String, onSaved: (LocalFile) -> Unit, onError: (String) -> Unit) {
        saveText(path.orEmpty(), name, text, { saved -> onSaved(BrowserFiles.import(saved, text)) }, onError)
    }
    fun chooseSave(path: String?, name: String, onChosen: (LocalFile) -> Unit, onError: (String) -> Unit) =
        chooseSaveDestination(path.orEmpty(), name, { onChosen(LocalFile(it)) }, onError)
    fun download(name: String, text: String, mime: String = "text/plain;charset=utf-8") = downloadText(name, text, mime)
    fun downloadBytes(name: String, bytes: ByteArray, mime: String) = downloadBinary(name, Base64.encode(bytes), mime)
    fun draft(key: String): String? = readStorage("skaldoria.draft.$key").takeIf { it.isNotEmpty() }
    fun autosave(key: String, text: String) = writeStorage("skaldoria.draft.$key", text)
    fun preference(key: String): String = readStorage("skaldoria.$key")
    fun preference(key: String, value: String) = writeStorage("skaldoria.$key", value)
}

private fun pickFile(accept: String, description: String, opened: (String, String) -> Unit, failed: (String) -> Unit): Unit =
    js("window.skaldoriaFiles.open(accept, description, opened, failed)")
private fun copyToClipboard(text: String, copied: () -> Unit, failed: (String) -> Unit): Unit =
    js("{ navigator.clipboard.writeText(text).then(copied).catch(e => failed(e.message)); }")
private fun pickProject(imported: (String, String) -> Unit, opened: (String) -> Unit, failed: (String) -> Unit): Unit =
    js("window.skaldoriaFiles.project(imported, opened, failed)")
private fun saveText(path: String, name: String, text: String, saved: (String) -> Unit, failed: (String) -> Unit): Unit =
    js("window.skaldoriaFiles.save(path, name, text, saved, failed)")
private fun chooseSaveDestination(path: String, name: String, chosen: (String) -> Unit, failed: (String) -> Unit): Unit =
    js("window.skaldoriaFiles.chooseSave(path, name, chosen, failed)")
private fun downloadText(name: String, text: String, mime: String): Unit = js("window.skaldoriaFiles.download(name, text, mime)")
private fun downloadBinary(name: String, base64: String, mime: String): Unit = js("window.skaldoriaFiles.binary(name, base64, mime)")
private fun readStorage(key: String): String = js("window.skaldoriaFiles.readStorage(key)")
private fun writeStorage(key: String, value: String): Unit = js("window.skaldoriaFiles.writeStorage(key, value)")

fun browserFailure(message: String): Unit = js("window.skaldoriaFiles.fail(message)")
fun confirmDiscard(): Boolean = js("window.confirm('Discard unsaved changes and open another document?')")
