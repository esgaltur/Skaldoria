package com.skaldoria.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BuiltinThemesTest {

    @Test
    fun testBuiltinThemesCompleteness() {
        val themes = BuiltinThemes.all
        assertEquals(5, themes.size)

        val themeNames = themes.map { it.name }.toSet()
        assertTrue(themeNames.contains("Skaldoria Dark"))
        assertTrue(themeNames.contains("Sleek Light"))
        assertTrue(themeNames.contains("Cyber Midnight"))
        assertTrue(themeNames.contains("Minimalist Editorial"))
        assertTrue(themeNames.contains("Navy & Gold"))
    }

    @Test
    fun testEveryThemeIsPublic() {
        assertEquals(5, BuiltinThemes.publicThemes.size)
        assertEquals(BuiltinThemes.all, BuiltinThemes.publicThemes)
        assertTrue(BuiltinThemes.publicThemes.any { it.id == "navy-gold" })
    }

    @Test
    fun testGetByIdFallback() {
        val skaldoria = BuiltinThemes.getById("skaldoria-dark")
        assertEquals("Skaldoria Dark", skaldoria.name)

        val cyber = BuiltinThemes.getById("cyber-midnight")
        assertEquals("Cyber Midnight", cyber.name)

        val navyGold = BuiltinThemes.getById("navy-gold")
        assertEquals("Navy & Gold", navyGold.name)

        // Decks saved under the theme's former id keep their look.
        val legacy = BuiltinThemes.getById("deutsche-borse")
        assertEquals("Navy & Gold", legacy.name)

        val fallback = BuiltinThemes.getById("non-existent-theme-id")
        assertEquals("Skaldoria Dark", fallback.name)
    }

    @Test
    fun testThemesHaveDistinctColors() {
        for (theme in BuiltinThemes.all) {
            assertTrue(theme.name.isNotBlank())
            assertTrue(theme.primary != theme.background, "Theme ${theme.name} primary must differ from background")
            assertTrue(theme.textPrimary != theme.background, "Theme ${theme.name} textPrimary must differ from background")
            assertTrue(theme.textPrimary != theme.surfaceVariant, "Theme ${theme.name} textPrimary must differ from surfaceVariant")
        }
    }
}
