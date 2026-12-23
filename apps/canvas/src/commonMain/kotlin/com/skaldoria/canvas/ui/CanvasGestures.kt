package com.skaldoria.canvas.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed

/**
 * Awaits the first pointer-down across *any* mouse button (primary, secondary, or middle).
 * Compose Foundation's [androidx.compose.foundation.gestures.awaitFirstDown] filters out
 * non-primary mouse buttons on Web/Wasm while accepting them on Desktop (b/384562201).
 */
private suspend fun AwaitPointerEventScope.awaitAnyButtonFirstDown(
    requireUnconsumed: Boolean = true
): PointerEvent {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        if (event.changes.isNotEmpty() && event.changes.all {
                if (requireUnconsumed) it.changedToDown() else it.changedToDownIgnoreConsumed()
            }
        ) {
            return event
        }
    }
}

/**
 * Unified pointer gesture detector for spatial whiteboard interactions.
 * Correctly distinguishes single-click, Shift+click, double-click, right-click,
 * middle-button pan drag, primary drag start/move/end, and cancellation without input deadlocks.
 */
suspend fun PointerInputScope.detectCanvasGestures(
    onTap: ((Offset) -> Unit)? = null,
    onShiftTap: ((Offset) -> Unit)? = null,
    onDoubleTap: ((Offset) -> Unit)? = null,
    onSecondaryClick: ((Offset) -> Unit)? = null,
    onDragStart: ((Offset) -> Unit)? = null,
    onDrag: ((change: PointerInputChange, dragAmount: Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    onShiftDragEnd: (() -> Unit)? = null,
    onDragCancel: (() -> Unit)? = null,
    onMiddleDrag: ((dragAmount: Offset) -> Unit)? = null,
    dragSlop: Float = 4f,
    consumeDown: Boolean = false
) {
    var lastTapTime = 0L
    var lastTapPosition = Offset.Zero

    awaitEachGesture {
        val downEvent = awaitAnyButtonFirstDown(requireUnconsumed = true)
        val down = downEvent.changes.first()
        val downPos = down.position
        val pointerId = down.id

        if (downEvent.buttons.isSecondaryPressed && onSecondaryClick != null) {
            down.consume()
            var movedTooFar = false
            while (true) {
                val upEvent = awaitPointerEvent()
                val change = upEvent.changes.firstOrNull { it.id == pointerId } ?: break
                if ((change.position - downPos).getDistance() > dragSlop * 3f) {
                    movedTooFar = true
                }
                if (change.changedToUpIgnoreConsumed()) {
                    change.consume()
                    if (!movedTooFar) {
                        onSecondaryClick.invoke(downPos)
                    }
                    break
                }
            }
            return@awaitEachGesture
        }

        if (consumeDown) down.consume()
        val downTime = down.uptimeMillis
        val downShiftPressed = downEvent.keyboardModifiers.isShiftPressed
        val startedWithMiddle = downEvent.buttons.isTertiaryPressed
        var isDragging = false
        var isMiddleDragging = false
        var accumulatedDrag = Offset.Zero

        val isDoubleTapCandidate = !downShiftPressed && onDoubleTap != null &&
            (downTime - lastTapTime < 350L) &&
            (downPos - lastTapPosition).getDistance() < 30f

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId }
            if (change == null) {
                if (isDragging) onDragCancel?.invoke()
                break
            }

            // A handler in an earlier pass claimed this change — the board's two-finger
            // pinch taking over from a card drag. The gesture is no longer ours. Scroll is
            // excluded: the workspace consumes every wheel event, and scrolling past a card
            // must not cancel a drag in progress.
            if (change.isConsumed && event.type != PointerEventType.Scroll) {
                if (isDragging) onDragCancel?.invoke()
                break
            }

            if (change.changedToUpIgnoreConsumed()) {
                change.consume()
                if (isDragging) {
                    if (!isMiddleDragging) {
                        val shiftEnded = downShiftPressed || event.keyboardModifiers.isShiftPressed
                        if (shiftEnded && onShiftDragEnd != null) {
                            onShiftDragEnd.invoke()
                        } else {
                            onDragEnd?.invoke()
                        }
                    }
                } else if (!startedWithMiddle) {
                    if (downShiftPressed && onShiftTap != null) {
                        onShiftTap.invoke(downPos)
                        lastTapTime = 0L
                        lastTapPosition = Offset.Zero
                    } else if (isDoubleTapCandidate) {
                        onDoubleTap.invoke(downPos)
                        lastTapTime = 0L
                        lastTapPosition = Offset.Zero
                    } else {
                        onTap?.invoke(downPos)
                        lastTapTime = downTime
                        lastTapPosition = downPos
                    }
                }
                break
            }

            val delta = change.position - change.previousPosition
            accumulatedDrag += delta
            var dragDelta = delta

            if (!isDragging && accumulatedDrag.getDistance() >= dragSlop) {
                isDragging = true
                isMiddleDragging = (startedWithMiddle || event.buttons.isTertiaryPressed) && onMiddleDrag != null
                if (!isMiddleDragging) onDragStart?.invoke(downPos)
                dragDelta = accumulatedDrag
            }

            if (isDragging) {
                change.consume()
                if (isMiddleDragging && onMiddleDrag != null) {
                    onMiddleDrag.invoke(dragDelta)
                } else {
                    onDrag?.invoke(change, dragDelta)
                }
            }
        }
    }
}
