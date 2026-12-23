package com.skaldoria.canvas.ui

import androidx.compose.ui.geometry.Offset

/** AWT's `preciseWheelRotation` is already in notch equivalents — high-resolution wheels fraction it. */
internal actual fun normalizeWheelDelta(delta: Offset): Offset = delta
