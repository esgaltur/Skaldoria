package com.skaldoria.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.theme.PresentationTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TOOLTIP_HOVER_DELAY_MS = 500L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTooltip(
    text: String,
    theme: PresentationTheme,
    shortcut: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    var hoverJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(tooltipState) {
        onDispose {
            hoverJob?.cancel()
            hoverJob = null
            tooltipState.dismiss()
        }
    }

    TooltipBox(
        // `rememberPlainTooltipPositionProvider` is deprecated in favour of this one, which
        // takes the anchor position explicitly; `Above` is the plain-tooltip default.
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        // A hover hint must not take the keyboard. Focusable by default, the tooltip took focus
        // whenever it appeared and never gave it back, so shortcuts went nowhere afterwards.
        focusable = false,
        // Disable Material3's built-in gesture interceptor: it detects long-presses on
        // PointerEventPass.Initial for mouse pointers too, so any click during a >400 ms frame
        // stall (e.g., while an audience popup shares the browser renderer thread) gets consumed
        // as a tooltip long-press instead of invoking the wrapped button's onClick.
        enableUserInput = false,
        tooltip = {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = theme.surface.copy(alpha = 0.96f),
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, theme.cardBorder),
                modifier = Modifier.padding(4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = text,
                        color = theme.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )

                    if (shortcut != null) {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = theme.surfaceVariant,
                            border = BorderStroke(1.dp, theme.cardBorder)
                        ) {
                            Text(
                                text = shortcut,
                                color = theme.primary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        },
        state = tooltipState,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.pointerInput(tooltipState) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        when (event.type) {
                            PointerEventType.Enter -> {
                                hoverJob?.cancel()
                                hoverJob = scope.launch {
                                    delay(TOOLTIP_HOVER_DELAY_MS)
                                    tooltipState.show()
                                }
                            }
                            PointerEventType.Exit, PointerEventType.Press -> {
                                hoverJob?.cancel()
                                hoverJob = null
                                if (tooltipState.isVisible) {
                                    tooltipState.dismiss()
                                }
                            }
                        }
                    }
                }
            }
        ) {
            content()
        }
    }
}
