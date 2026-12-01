package com.skaldoria.export

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.ProvideDeckEnvironment
import com.skaldoria.ui.components.SlideSurface
import com.skaldoria.ui.components.preloadSlideImage
import org.jetbrains.skia.EncodedImageFormat
import com.skaldoria.platform.LocalFile as File

/**
 * Renders a whole slide to a 1080p PNG with the same composables the deck window draws.
 *
 * The image export used to draw slides a second time with Java2D: diagrams became a
 * "MERMAID DIAGRAM" placeholder over their source, code was cut at seven lines, text never
 * wrapped, and every layout rule lived in two places that had already drifted apart. A slide
 * now has one renderer, whichever surface shows it.
 */
internal object SlideImageRenderer {

    const val WIDTH_PX = 1920
    const val HEIGHT_PX = 1080

    /** Slides are designed on a 1280 × 720 dp canvas; 1.5 maps it exactly onto 1080p. */
    private val DENSITY = Density(1.5f)

    /**
     * @param baseDir where relative image paths resolve, as in the deck window.
     * @throws IllegalStateException if the frame cannot be encoded.
     */
    fun renderPng(slide: Slide, theme: PresentationTheme, totalSlides: Int, baseDir: File?): ByteArray {
        // An offscreen scene draws one frame and cannot wait for SlideImage's asynchronous
        // load, so images are decoded into its cache first; otherwise every picture would
        // export as a loading spinner.
        slide.elements.filterIsInstance<SlideElement.Image>().forEach { preloadSlideImage(it.url, baseDir) }

        val scene = ImageComposeScene(width = WIDTH_PX, height = HEIGHT_PX, density = DENSITY) {
            // No audience URL: an exported image must not carry a live, session-bound address.
            ProvideDeckEnvironment(baseDir = baseDir, audienceUrl = null) {
                SlideSurface(slide = slide, theme = theme, totalSlides = totalSlides, modifier = Modifier.fillMaxSize())
            }
        }
        // ImageComposeScene is not Closeable, so this is try/finally rather than `use`.
        return try {
            scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes
                ?: error("Slide ${slide.index + 1} could not be encoded as PNG")
        } finally {
            scene.close()
        }
    }
}
