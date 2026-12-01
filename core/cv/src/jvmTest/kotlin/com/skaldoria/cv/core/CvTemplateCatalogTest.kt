package com.skaldoria.cv.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CvTemplateCatalogTest {
    @Test
    fun `metadata names resolve every unique template`() {
        assertEquals(CvTemplateId.entries.size, CvTemplateCatalog.all.map { it.metadataValue }.toSet().size)
        CvTemplateCatalog.all.forEach { template ->
            assertEquals(template, CvTemplateCatalog.fromMetadata(" ${template.metadataValue.uppercase()} "))
        }
        assertNull(CvTemplateCatalog.fromMetadata("unknown"))
    }

    @Test
    fun `every ATS template has readable page geometry`() {
        CvTemplateCatalog.all.forEach { template ->
            val layout = template.layout

            assertTrue(layout.horizontalMargin in 45.0..57.0, template.displayName)
            assertTrue(layout.bodySize in 10.0..12.0, template.displayName)
            assertTrue(layout.bodyLineHeight > layout.bodySize, template.displayName)
            assertTrue(layout.bottomReserved > 0.0, template.displayName)
        }
    }
}
