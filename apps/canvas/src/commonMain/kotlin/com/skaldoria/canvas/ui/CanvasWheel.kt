package com.skaldoria.canvas.ui

import androidx.compose.ui.geometry.Offset

/**
 * Normalizes a raw wheel [delta] to **notch equivalents**, the unit [com.skaldoria.canvas.state.CanvasState]'s
 * wheel pan and zoom are tuned for: 1.0 is one detent of a physical mouse wheel.
 *
 * The platforms disagree about what `scrollDelta` means, and the disagreement is not small:
 *  - Desktop delivers AWT's `preciseWheelRotation` — already ~1 per notch.
 *  - Web/Wasm delivers the browser's raw `WheelEvent` pixels — ~100 per notch in Chrome,
 *    ~3 *lines* per notch in Firefox. Feeding those straight into notch-tuned math teleported
 *    the board thousands of pixels per notch and saturated every zoom step at its clamp.
 */
internal expect fun normalizeWheelDelta(delta: Offset): Offset

/**
 * The pure heart of the web normalization, split out so it is testable without a DOM.
 *
 * [deltaMode] is the browser's `WheelEvent.deltaMode`: 0 pixels, 1 lines, 2 pages.
 * A pixel notch is ~100px (Chrome/Edge/Safari); a line notch is ~3 lines (Firefox's default
 * for physical wheels); a page is treated as eight notches of travel.
 */
internal fun wheelNotchesForMode(delta: Offset, deltaMode: Int): Offset {
    val perNotch = when (deltaMode) {
        1 -> 3f
        2 -> 0.125f
        else -> 100f
    }
    return Offset(delta.x / perNotch, delta.y / perNotch)
}
