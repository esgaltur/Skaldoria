@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.skaldoria.platform

actual class LocalFile actual constructor(path: String) {
    private val path = path.replace('\\', '/').removeSuffix("/")
    actual constructor(parent: LocalFile?, child: String) : this(parent?.let { "${it.path}/$child" } ?: child)
    actual fun getName(): String = path.substringAfterLast('/')
    actual fun getAbsolutePath(): String = path
    actual fun getParentFile(): LocalFile? = path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let(::LocalFile)
    actual fun isDirectory(): Boolean = BrowserFiles.paths.any { it.startsWith("$path/") }
    actual fun isFile(): Boolean = path in BrowserFiles.paths
    actual fun exists(): Boolean = isFile() || isDirectory()
    actual fun mkdirs(): Boolean = true
    actual fun createNewFile(): Boolean {
        if (exists()) return false
        BrowserFiles.import(path, "")
        return true
    }
    actual fun listFiles(): Array<LocalFile>? = BrowserFiles.paths.filter { it.startsWith("$path/") }
        .map { it.removePrefix("$path/").substringBefore('/') }.distinct().map { LocalFile(this, it) }.toTypedArray()
    override fun equals(other: Any?): Boolean = other is LocalFile && path == other.path
    override fun hashCode(): Int = path.hashCode()
}

/** Files are read asynchronously before publication; synchronous domain code sees a snapshot. */
object BrowserFiles {
    private val contents = mutableMapOf<String, String>()
    val paths: Set<String> get() = contents.keys
    fun import(path: String, text: String): LocalFile = LocalFile(path).also { contents[it.absolutePath] = text }
    fun text(file: LocalFile): String = contents[file.absolutePath] ?: error("File has not been opened: ${file.name}")
}

actual fun LocalFile.readText(): String = BrowserFiles.text(this)
actual fun <T> platformSynchronized(lock: Any, action: () -> T): T = action()
actual fun monotonicNanos(): Long = (performanceMillis() * 1_000_000).toLong()
private fun performanceMillis(): Double = js("performance.now()")
actual fun copyText(text: String): Unit = js("""{
    const fallback = () => {
        const active = document.activeElement; const field = document.createElement('textarea');
        field.value=text; field.style.cssText='position:fixed;left:-9999px'; document.body.appendChild(field); field.select();
        try { if (!document.execCommand('copy')) window.skaldoriaFiles.fail('Could not copy to clipboard'); }
        catch(e) { window.skaldoriaFiles.fail('Could not copy: '+e.message); }
        finally { field.remove(); active?.focus(); }
    };
    if(navigator.clipboard?.writeText) navigator.clipboard.writeText(text).catch(fallback); else fallback();
}""")
actual fun openInDefaultApp(path: String): Unit = Unit // A browser download is already offered by Save.
actual fun wallClockText(): String = js("new Date().toLocaleTimeString([], {hour12:false})")
actual fun backgroundIoContext(): kotlin.coroutines.CoroutineContext = kotlinx.coroutines.Dispatchers.Default
actual fun <K, V> concurrentMutableMap(): MutableMap<K, V> = mutableMapOf()
actual fun resolveProjectFile(root: LocalFile, relative: String): LocalFile? {
    if (relative.startsWith('/') || relative.contains('\\') || relative.contains(':')) return null
    val segments = mutableListOf<String>()
    for (segment in relative.split('/')) when (segment) {
        "", "." -> Unit
        ".." -> if (segments.isEmpty()) return null else segments.removeAt(segments.lastIndex)
        else -> segments += segment
    }
    return segments.takeIf { it.isNotEmpty() }?.let { LocalFile(root, it.joinToString("/")) }
}
actual fun writeProjectFile(file: LocalFile, text: String) { BrowserFiles.import(file.absolutePath, text) }
actual fun rejectProjectPath(message: String): Nothing = throw IllegalArgumentException(message)
