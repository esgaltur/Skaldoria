@file:OptIn(ExperimentalWasmJsInterop::class)
package com.skaldoria.canvas.ui

import androidx.compose.ui.geometry.Offset

/**
 * Compose forwards the browser's raw wheel pixels without the `deltaMode` that says whether
 * they are pixels (Chrome, ~100/notch) or lines (Firefox, ~3/notch). A capture-phase listener
 * on `window` sees every wheel event *before* Compose's canvas listener, so the mode recorded
 * here always belongs to the event Compose is about to dispatch. Passive and capture-only:
 * it never prevents default or competes with Compose's own handling.
 */
private var lastWheelDeltaMode = 0
private var wheelModeTrackerInstalled = false

internal actual fun normalizeWheelDelta(delta: Offset): Offset {
    if (!wheelModeTrackerInstalled) {
        wheelModeTrackerInstalled = true
        installWheelModeTracker { lastWheelDeltaMode = it }
    }
    return wheelNotchesForMode(delta, lastWheelDeltaMode)
}

private fun installWheelModeTracker(onMode: (Int) -> Unit): Unit =
    js("window.addEventListener('wheel', (e) => onMode(e.deltaMode), { capture: true, passive: true })")
