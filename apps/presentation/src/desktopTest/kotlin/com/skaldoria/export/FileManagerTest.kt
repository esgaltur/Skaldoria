package com.skaldoria.export

import com.skaldoria.PresentationStateTestBase
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileManagerTest : PresentationStateTestBase() {

    @Test
    fun `saving to the current path replaces the deck and leaves no temporary file`() {
        val root = Files.createTempDirectory("file_manager_").toFile()
        try {
            val deck = File(root, "talk.md").apply { writeText("# Old") }
            var saved: String? = null

            FileManager.saveMarkdownFile(deck.absolutePath, "# New") { saved = it }

            assertEquals("# New", deck.readText())
            assertEquals(deck.absolutePath, saved)
            assertEquals(listOf("talk.md"), root.list()!!.toList())
        } finally {
            root.deleteRecursively()
        }
    }
}
