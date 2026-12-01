package com.skaldoria.cv.core.layout

import com.skaldoria.cv.core.CvMarkdownAdapter
import com.skaldoria.cv.core.CvPaperSize
import com.skaldoria.cv.core.CvTemplateId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfessionalTemplateTest {
    private val measurer = FixedPitchMeasurer()

    private fun resolve(markdown: String) = CvLayoutEngine.resolve(
        document = CvMarkdownAdapter().parse(markdown),
        layout = CvTemplateId.ProfessionalAts.layout,
        paper = CvPaperSize.A4,
        measurer = measurer
    )

    @Test
    fun `role company and dates form a quiet readable hierarchy without losing text`() {
        val resolved = resolve(
            """
            |# Alex Morgan
            |
            |## Work Experience
            |
            |### Operations Analyst, Process Excellence — Northwind | 2023–Present
            |
            |- Coordinate implementation assignments.
            """.trimMargin()
        )
        val blocks = resolved.pages.single().elements.filterIsInstance<CvPageElement.TextBlock>()
        val role = blocks.single { it.text.plainText == "Operations Analyst, Process Excellence" }
        val details = blocks.single { it.text.plainText == "Northwind | 2023–Present" }

        assertEquals(CvFontWeight.SemiBold, role.style.weight)
        assertEquals(CvColorRole.SecondaryText, details.style.color)
        assertTrue(details.style.sizePt < role.style.sizePt)
        assertFalse(blocks.any { "— Northwind |" in it.text.plainText })
        assertTrue("Coordinate implementation assignments." in resolved.extractText())
    }

    @Test
    fun `professional header closes with an accent rule before the first section`() {
        val resolved = resolve("# Candidate\n\nLocation: Prague\n\n## Profile\n\nText.")
        val elements = resolved.pages.single().elements
        val headerRule = elements.filterIsInstance<CvPageElement.Rule>().first()
        val section = elements.filterIsInstance<CvPageElement.TextBlock>().first { it.text.plainText == "Profile" }

        assertEquals(CvTemplateId.ProfessionalAts.layout.headerRuleThickness, headerRule.thicknessPt)
        assertEquals(CvColorRole.Accent, headerRule.color)
        assertTrue(headerRule.yPt < section.yPt)
    }

    @Test
    fun `entries without metadata conventions remain intact`() {
        val resolved = resolve("# Candidate\n\n## Projects\n\n### Community Leadership\n\n- Mentored volunteers.")
        val blocks = resolved.pages.single().elements.filterIsInstance<CvPageElement.TextBlock>()

        assertTrue(blocks.any { it.text.plainText == "Community Leadership" })
        assertFalse(blocks.any { it.text.plainText.endsWith(" | ") })
    }
}
