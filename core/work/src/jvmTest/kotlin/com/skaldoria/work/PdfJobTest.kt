package com.skaldoria.work

import com.esgaltur.offthread.InProcessExecutor
import com.esgaltur.offthread.run
import com.skaldoria.cv.core.*
import com.skaldoria.cv.core.layout.*
import com.skaldoria.cv.core.pdf.*
import kotlinx.coroutines.test.runTest
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.test.*

class PdfJobTest {
    @Test
    fun worker_serialization_preserves_preview_geometry_and_searchable_unicode_text() = runTest {
        val text = "Žluťoučký kůň — résumé"
        val style = CvTextStyle(CvFontRole.Body, 10.5, 14.0)
        val layout = CvResolvedLayout(CvPaperSize.A4, listOf(CvLayoutPage(1, listOf(
            CvPageElement.TextBlock(0.0, 0.0, CvMeasuredText(listOf(CvTextLine(listOf(
                CvPositionedRun(text, 0.0, 250.0)
            ), 0.0, 11.0, 14.0)), 14.0), style)
        ), null)), "Résumé", "Ada")
        val font = File("apps/cv/src/desktopMain/resources/fonts/Roboto.ttf").readBytes()
        val palette = CvPdfPalette(0x111111, 0x444444, 0x003366, 0x999999)
        val request = CvPdfRequest(layout, CvTemplateCatalog.default.layout, font, null, palette)
        val bytes = InProcessExecutor(suiteJobRegistry).run(SuiteJobs.cvPdf, request)
        val direct = CvPdfRenderer.render(layout, request.template, CvPdfFonts(TrueTypeFont.parse(font)), palette)
        assertContentEquals(direct, bytes)
        Loader.loadPDF(bytes).use { pdf ->
            assertEquals(1, pdf.numberOfPages)
            assertTrue(PDFTextStripper().getText(pdf).contains(text))
            assertEquals(595.28f, pdf.getPage(0).mediaBox.width, 0.01f)
        }
    }
}
