package com.skaldoria.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.pointer.PointerIcon
import com.skaldoria.theme.PresentationTheme

@Composable
actual fun rememberThemedPointerIcon(theme: PresentationTheme): PointerIcon? = null

@Composable
actual fun rememberBlankPointerIcon(): PointerIcon = PointerIcon.Crosshair
