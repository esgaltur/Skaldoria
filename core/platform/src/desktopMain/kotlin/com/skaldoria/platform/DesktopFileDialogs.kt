package com.skaldoria.platform

import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/**
 * Native desktop open/save file pickers with cross-platform extension filtering.
 *
 * On Windows, JDK's `java.awt.FileDialog.setFilenameFilter` is ignored by Win32 `GetOpenFileName`,
 * so open dialogs also populate `dialog.file` with a semicolon-delimited wildcard pattern
 * (`*.md;*.markdown;*.mdpres;...`) which Windows Explorer applies immediately. On macOS and Linux,
 * `FilenameFilter` filters natively while `dialog.file` remains unset so it is not treated as a
 * literal filename.
 */
object DesktopFileDialogs {

    fun chooseOpenFile(
        title: String,
        filter: FileTypeFilter,
        parent: Frame? = null,
        initialDirectory: String? = null
    ): File? {
        val dialog = FileDialog(parent, title, FileDialog.LOAD)
        configureOpenDialog(dialog, filter, initialDirectory)
        dialog.isVisible = true
        return selectedFile(dialog)
    }

    fun chooseSaveFile(
        title: String,
        suggestedName: String,
        filter: FileTypeFilter,
        parent: Frame? = null,
        initialDirectory: String? = null,
        enforceExtension: Boolean = true
    ): File? {
        val dialog = FileDialog(parent, title, FileDialog.SAVE)
        configureSaveDialog(dialog, suggestedName, filter, initialDirectory)
        dialog.isVisible = true
        val chosen = selectedFile(dialog) ?: return null
        return if (enforceExtension) ensureExtension(chosen, filter) else chosen
    }

    internal fun configureOpenDialog(
        dialog: FileDialog,
        filter: FileTypeFilter,
        initialDirectory: String? = null,
        osName: String = System.getProperty("os.name").orEmpty()
    ) {
        if (!initialDirectory.isNullOrBlank()) dialog.directory = initialDirectory
        dialog.setFilenameFilter { _, name -> filter.matches(name) }
        if (isWindows(osName)) {
            dialog.file = filter.windowsWildcardPattern()
        }
    }

    internal fun configureSaveDialog(
        dialog: FileDialog,
        suggestedName: String,
        filter: FileTypeFilter,
        initialDirectory: String? = null
    ) {
        if (!initialDirectory.isNullOrBlank()) dialog.directory = initialDirectory
        dialog.setFilenameFilter { _, name -> filter.matches(name) }
        dialog.file = suggestedName
    }

    internal fun ensureExtension(file: File, filter: FileTypeFilter): File {
        if (filter.matches(file.name)) return file
        return File(file.parentFile, "${file.name}.${filter.defaultExtension}")
    }

    internal fun isWindows(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
        osName.startsWith("Windows", ignoreCase = true)

    private fun selectedFile(dialog: FileDialog): File? {
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(dir, name)
    }
}
