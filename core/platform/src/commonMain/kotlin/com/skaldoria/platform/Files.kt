package com.skaldoria.platform

/** A file already granted to the application, native on desktop and imported in a browser. */
expect class LocalFile {
    constructor(path: String)
    constructor(parent: LocalFile?, child: String)
    fun getName(): String
    fun getAbsolutePath(): String
    fun getParentFile(): LocalFile?
    fun isDirectory(): Boolean
    fun isFile(): Boolean
    fun exists(): Boolean
    fun mkdirs(): Boolean
    fun createNewFile(): Boolean
    fun listFiles(): Array<LocalFile>?
}

val LocalFile.name: String get() = getName()
val LocalFile.absolutePath: String get() = getAbsolutePath()
val LocalFile.parentFile: LocalFile? get() = getParentFile()
val LocalFile.isDirectory: Boolean get() = isDirectory()
val LocalFile.isFile: Boolean get() = isFile()
val LocalFile.nameWithoutExtension: String get() = name.substringBeforeLast('.', name)
expect fun LocalFile.readText(): String

/** Platform synchronization preserves the desktop companion's concurrent access contract. */
expect fun <T> platformSynchronized(lock: Any, action: () -> T): T
expect fun monotonicNanos(): Long
expect fun copyText(text: String)
expect fun openInDefaultApp(path: String)
expect fun wallClockText(): String
expect fun backgroundIoContext(): kotlin.coroutines.CoroutineContext
expect fun <K, V> concurrentMutableMap(): MutableMap<K, V>
expect fun resolveProjectFile(root: LocalFile, relative: String): LocalFile?
expect fun writeProjectFile(file: LocalFile, text: String)
expect fun rejectProjectPath(message: String): Nothing
