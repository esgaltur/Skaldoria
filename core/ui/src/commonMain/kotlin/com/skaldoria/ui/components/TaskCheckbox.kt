package com.skaldoria.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skaldoria.theme.PresentationTheme

/**
 * The check box of a GFM task item, drawn rather than typeset so it reads as a control at any
 * slide scale. Shared by the slide renderers and the canvas cards so a task looks the same
 * everywhere it appears.
 *
 * [checked] null is a plain bullet sharing a task list: it renders as the usual dot, because
 * GFM keeps such an item uncheckable.
 */
@Composable
fun TaskCheckbox(
    checked: Boolean?,
    theme: PresentationTheme,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    if (checked == null) {
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(size * 0.42f)
                    .clip(CircleShape)
                    .background(theme.primary)
            )
        }
        return
    }

    val shape = RoundedCornerShape(size * 0.24f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .then(
                if (checked) {
                    Modifier.background(theme.primary)
                } else {
                    Modifier
                        .background(theme.surface.copy(alpha = 0.35f))
                        .border(1.5.dp, theme.textSecondary.copy(alpha = 0.65f), shape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Done",
                tint = Color.White,
                modifier = Modifier.size(size * 0.72f)
            )
        }
    }
}
