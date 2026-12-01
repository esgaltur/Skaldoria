package com.skaldoria.platform

actual typealias LocalFile = java.io.File

actual fun LocalFile.readText(): String = readText(Charsets.UTF_8)
actual fun <T> platformSynchronized(lock: Any, action: () -> T): T = synchronized(lock, action)
actual fun monotonicNanos(): Long = System.nanoTime()
actual fun copyText(text: String) {
    java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
}
actual fun openInDefaultApp(path: String) {
    if (java.awt.Desktop.isDesktopSupported()) runCatching { java.awt.Desktop.getDesktop().open(java.io.File(path)) }
}
actual fun wallClockText(): String = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
actual fun backgroundIoContext(): kotlin.coroutines.CoroutineContext = kotlinx.coroutines.Dispatchers.IO
actual fun <K, V> concurrentMutableMap(): MutableMap<K, V> = java.util.concurrent.ConcurrentHashMap<K, V>()
actual fun resolveProjectFile(root: LocalFile, relative: String): LocalFile? = try {
    val canonical = root.canonicalFile.toPath()
    LocalFile(root.canonicalFile, relative).canonicalFile.takeIf { it.toPath() != canonical && it.toPath().startsWith(canonical) }
} catch (_: Exception) { null }
actual fun writeProjectFile(file: LocalFile, text: String) = com.skaldoria.core.io.AtomicFileWriter.write(file, text)
actual fun rejectProjectPath(message: String): Nothing = throw SecurityException(message)
