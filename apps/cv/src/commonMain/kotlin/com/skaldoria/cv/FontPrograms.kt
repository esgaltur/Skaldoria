package com.skaldoria.cv
import androidx.compose.ui.text.font.FontFamily
import com.skaldoria.cv.core.CvFontId
import com.skaldoria.cv.core.pdf.CvPdfFonts
import com.skaldoria.cv.core.pdf.TrueTypeFont
class LoadedCvFont(
    val family: FontFamily,
    val resolvedName: String,
    val regular: ByteArray,
    val italic: ByteArray?,
    val notice: String?
) {
    /**
     * The same bytes parsed for embedding. Lazy and held here because [CvFontProgram] caches this
     * object: the coverage check runs on every keystroke and must not re-parse the font each time.
     */
    val pdfFonts: CvPdfFonts by lazy {
        CvPdfFonts(
            regular = TrueTypeFont.parse(regular),
            italic = italic?.let(TrueTypeFont::parse)
        )
    }
}

expect object CvFontProgram { fun load(fontId: CvFontId): LoadedCvFont }
data class ResolvedCvFont(val family: FontFamily, val resolvedName: String, val isFallback: Boolean, val isBundled: Boolean = false)
expect object CvFontResolver { fun resolve(fontId: CvFontId): ResolvedCvFont }
expect object CvExamples { fun softwareEngineer(): String }
