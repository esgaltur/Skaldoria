package com.skaldoria.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.pointer.PointerIcon
import com.skaldoria.theme.PresentationTheme

/**
 * The themed pointer for [theme], rebuilt only when the palette's contrast decision changes.
 *
 * Keyed on the resolved colours rather than the theme: every dark palette yields the same
 * pointer, so switching between them costs nothing.
 */
@Composable
expect fun rememberThemedPointerIcon(theme: PresentationTheme): PointerIcon?

/**
 * A cursor icon used while the laser pointer overlay is active so only the rendered laser dot
 * stands out on screen.
 */
@Composable
expect fun rememberBlankPointerIcon(): PointerIcon
