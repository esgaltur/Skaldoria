package com.skaldoria.state

import com.skaldoria.PresentationStateTestBase
import com.skaldoria.theme.BuiltinThemes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * AUT-01: `T` cycles colour themes.
 *
 * The README shortcut table has documented this since before 1.2.0. There was no `Key.T`
 * anywhere in the source, so the key did nothing — the table described a feature that had
 * never been bound.
 */
class ThemeCyclingTest : PresentationStateTestBase() {

    @Test
    fun `cycling advances to the next available theme`() {
        val state = presentationState()
        val first = state.currentTheme

        state.cycleTheme()

        assertTrue(state.currentTheme.id != first.id, "the theme must actually change")
        assertTrue(state.availableThemes.any { it.id == state.currentTheme.id })
    }

    @Test
    fun `cycling visits every public theme and wraps`() {
        val state = presentationState()
        val expected = state.availableThemes.size
        val start = state.currentTheme.id

        val seen = mutableSetOf(start)
        repeat(expected) {
            state.cycleTheme()
            seen += state.currentTheme.id
        }

        assertEquals(expected, seen.size, "every available theme should be reachable")
        assertEquals(start, state.currentTheme.id, "a full cycle returns to the start")
    }

    @Test
    fun `cycling includes the navy and gold theme`() {
        // Every built-in theme is available, so the navy-and-gold theme is part of the rotation
        // without any unlock.
        val state = presentationState()
        val seen = mutableSetOf<String>()
        repeat(state.availableThemes.size + 1) {
            state.cycleTheme()
            seen += state.currentTheme.id
        }

        assertTrue(
            seen.contains(BuiltinThemes.NavyGold.id),
            "the navy-and-gold theme should be reachable by cycling"
        )
    }

    @Test
    fun `cycling from a theme no longer available starts from the beginning`() {
        // A current theme outside the available list (e.g. a retired id) must not stick or
        // throw; cycling recovers to a real theme.
        val state = presentationState()
        state.currentTheme = BuiltinThemes.SkaldoriaDark.copy(id = "retired-theme")

        state.cycleTheme()

        assertTrue(state.availableThemes.any { it.id == state.currentTheme.id })
    }
}
