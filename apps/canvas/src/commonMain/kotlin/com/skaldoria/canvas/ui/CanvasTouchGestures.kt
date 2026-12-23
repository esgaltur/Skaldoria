package com.skaldoria.canvas.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed

/**
 * Touch navigation for the spatial board: one finger pans empty canvas, two fingers pinch-zoom
 * and pan anywhere, a tap selects and a double-tap creates — the mouse contract translated to
 * touch, so the web board works on a tablet or phone.
 *
 * Runs in the [PointerEventPass.Initial] pass so it can claim a touch before the mouse-oriented
 * detectors (which require an unconsumed down) see it. A first finger that lands on a card is
 * left unconsumed so the card's own tap/drag/edit gestures keep working; the moment a second
 * finger lands, the pinch takes over and consumes the stream, which cancels any card drag in
 * progress — [detectCanvasGestures] bails out of a gesture whose changes were claimed elsewhere.
 */
suspend fun PointerInputScope.detectCanvasTouchGestures(
    hitsNode: (Offset) -> Boolean,
    onPan: (Offset) -> Unit,
    onZoom: (factor: Float, focalScreen: Offset) -> Unit,
    onTap: (Offset) -> Unit,
    onDoubleTap: (Offset) -> Unit,
    touchSlop: Float = 8f
) {
    var lastTapTime = 0L
    var lastTapPosition = Offset.Zero

    awaitEachGesture {
        val pointers = linkedMapOf<PointerId, Offset>()
        var ownsGesture = false
        var panning = false
        var accumulated = Offset.Zero
        var downPosition = Offset.Zero
        var downTime = 0L
        var previousCentroid = Offset.Zero
        var previousSpan = 0f

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            var touchChanges = 0
            for (change in event.changes) {
                if (change.type != PointerType.Touch) continue
                touchChanges++
                when {
                    change.changedToDown() -> {
                        if (pointers.isEmpty()) {
                            downPosition = change.position
                            downTime = change.uptimeMillis
                            ownsGesture = !hitsNode(change.position)
                            if (ownsGesture) change.consume()
                        } else {
                            change.consume()
                        }
                        pointers[change.id] = change.position
                    }

                    change.changedToUpIgnoreConsumed() -> {
                        pointers.remove(change.id)
                        if (pointers.isEmpty()) {
                            if (ownsGesture && !panning && accumulated.getDistance() < touchSlop) {
                                change.consume()
                                val isDouble = downTime - lastTapTime < 350L &&
                                    (downPosition - lastTapPosition).getDistance() < 30f
                                if (isDouble) {
                                    onDoubleTap(downPosition)
                                    lastTapTime = 0L
                                    lastTapPosition = Offset.Zero
                                } else {
                                    onTap(downPosition)
                                    lastTapTime = downTime
                                    lastTapPosition = downPosition
                                }
                            }
                        } else if (pointers.size == 1) {
                            // A pinch ended with one finger still down: it continues as a pan,
                            // from wherever it is now, without re-crossing the slop.
                            ownsGesture = true
                            panning = true
                            accumulated = Offset.Zero
                            previousSpan = 0f
                        }
                    }

                    change.pressed -> {
                        val previous = pointers[change.id] ?: continue
                        val delta = change.position - previous
                        pointers[change.id] = change.position
                        if (pointers.size >= 2) continue // pinch math runs after the loop
                        if (ownsGesture) {
                            accumulated += delta
                            if (!panning && accumulated.getDistance() >= touchSlop) {
                                panning = true
                                onPan(accumulated)
                                change.consume()
                            } else if (panning) {
                                if (delta != Offset.Zero) onPan(delta)
                                change.consume()
                            }
                        }
                    }
                }
            }

            if (pointers.size >= 2) {
                var centroid = Offset.Zero
                for (position in pointers.values) centroid += position
                centroid /= pointers.size.toFloat()
                var span = 0f
                for (position in pointers.values) span += (position - centroid).getDistance()
                span /= pointers.size

                if (previousSpan > 0f) {
                    val panDelta = centroid - previousCentroid
                    if (panDelta != Offset.Zero) onPan(panDelta)
                    if (span > 0f) {
                        val factor = span / previousSpan
                        if (factor != 1f) onZoom(factor, centroid)
                    }
                }
                previousCentroid = centroid
                previousSpan = span
                for (change in event.changes) {
                    if (change.type == PointerType.Touch) change.consume()
                }
            }

            if (touchChanges > 0 && pointers.isEmpty()) break
        }
    }
}
