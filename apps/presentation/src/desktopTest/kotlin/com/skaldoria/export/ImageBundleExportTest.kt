package com.skaldoria.export

import com.skaldoria.RenderEnvironment
import com.skaldoria.markdown.parser.MarkdownSlideParser
import com.skaldoria.theme.BuiltinThemes
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The ZIP image export renders slides with the deck's own composables.
 *
 * It used to redraw slides with Java2D, so its output could not be trusted to match the deck —
 * diagrams were a text placeholder, code stopped at seven lines.
 */
class ImageBundleExportTest {

    private val root: File = Files.createTempDirectory("image_bundle_").toFile()

    @BeforeTest
    fun requireDisplay() = RenderEnvironment.requireDisplay()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private val slides = MarkdownSlideParser.parse(
        """
        # Deck

        ---

        ## Pipeline

        ```mermaid
        flowchart LR
            A[Parse] --> B[Layout] --> C[Render]
        ```

        ---

        ## Before and after

        ```kotlin
        val total = items.sumOf { it.price }
        ```

        ```kotlin
        val total = items.fold(0) { acc, it -> acc + it.price }
        ```
        """.trimIndent()
    )

    @Test
    fun `every slide becomes one 1080p PNG in deck order`() {
        val target = File(root, "slides.zip")

        DeckExporter.writeImageBundle(target, slides, BuiltinThemes.SkaldoriaDark, baseDir = null)

        ZipFile(target).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertEquals(listOf("slide_01.png", "slide_02.png", "slide_03.png"), names)
            names.forEach { name ->
                val image = ImageIO.read(zip.getInputStream(zip.getEntry(name)))
                assertEquals(SlideImageRenderer.WIDTH_PX, image.width)
                assertEquals(SlideImageRenderer.HEIGHT_PX, image.height)
            }
        }
    }

    @Test
    fun `a slide holding only code blocks exports its code rather than an empty frame`() {
        val png = SlideImageRenderer.renderPng(slides[2], BuiltinThemes.SkaldoriaDark, slides.size, baseDir = null)
        val image = ImageIO.read(png.inputStream())

        // Below the title band, where both code blocks sit. The old layout dropped them, and the
        // old exporter drew only what the layout kept, so this region was plain background.
        val background = image.getRGB(10, image.height / 2)
        var differing = 0
        for (y in 250 until 800 step 4) for (x in 60 until 1860 step 4) {
            if (image.getRGB(x, y) != background) differing++
        }
        assertTrue(differing > 2_000, "expected code in the content area, found $differing differing samples")
    }
}
