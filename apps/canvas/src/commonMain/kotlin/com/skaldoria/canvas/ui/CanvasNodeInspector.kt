package com.skaldoria.canvas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.canvas.model.CanvasNode
import com.skaldoria.canvas.model.NodeColor
import com.skaldoria.canvas.model.NodeShape
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.shared.ui.components.EditorTooltip
import com.skaldoria.shared.ui.theme.Themes
import com.skaldoria.theme.PresentationTheme

/**
 * Floating glassmorphism inspector HUD for one or more selected canvas nodes.
 * Provides quick access to editing, shape switching, color palette, z-order, duplication, and deletion
 * across every [NodeShape] — including shapes without a header bar.
 */
@Composable
fun CanvasNodeInspector(
    selectedNodes: List<CanvasNode>,
    state: CanvasState,
    theme: PresentationTheme,
    inlineEditorController: CanvasInlineEditorController? = null,
    modifier: Modifier = Modifier
) {
    if (selectedNodes.isEmpty()) return

    val hudShape = RoundedCornerShape(12.dp)
    val tooltipTheme = if (theme.isDark) Themes.Nord else Themes.Light
    val singleNode = selectedNodes.singleOrNull()
    val sharedShape = selectedNodes.map { it.shape }.distinct().singleOrNull()
    val sharedColor = selectedNodes.map { it.color }.distinct().singleOrNull()
    val isEditingSingle = singleNode != null && state.editingNodeId == singleNode.id
    val isSourceDrawerOpen = singleNode != null && state.sourceDrawerNodeId == singleNode.id

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Whimsical inline formatting bar appears above the HUD while typing inside a node.
        if (isEditingSingle && inlineEditorController != null) {
            Surface(
                modifier = Modifier
                    .testTag(CanvasTestTags.FormattingBar)
                    .shadow(10.dp, hudShape)
                    .clip(hudShape)
                    .border(1.dp, theme.cardBorder.copy(alpha = 0.8f), hudShape),
                color = theme.surface.copy(alpha = 0.96f),
                shape = hudShape
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    FormattingChipButton(
                        glyph = "H",
                        tooltip = "${CanvasFormattingAction.Heading.label} (${CanvasFormattingAction.Heading.shortcutHint})",
                        tooltipTheme = tooltipTheme,
                        theme = theme,
                        tag = CanvasTestTags.formatAction(CanvasFormattingAction.Heading.name),
                        onClick = { inlineEditorController.format(CanvasFormattingAction.Heading) }
                    )
                    FormattingChipButton(
                        glyph = "B",
                        tooltip = "${CanvasFormattingAction.Bold.label} (${CanvasFormattingAction.Bold.shortcutHint})",
                        tooltipTheme = tooltipTheme,
                        theme = theme,
                        tag = CanvasTestTags.formatAction(CanvasFormattingAction.Bold.name),
                        fontWeight = FontWeight.ExtraBold,
                        onClick = { inlineEditorController.format(CanvasFormattingAction.Bold) }
                    )
                    FormattingChipButton(
                        glyph = "I",
                        tooltip = "${CanvasFormattingAction.Italic.label} (${CanvasFormattingAction.Italic.shortcutHint})",
                        tooltipTheme = tooltipTheme,
                        theme = theme,
                        tag = CanvasTestTags.formatAction(CanvasFormattingAction.Italic.name),
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        onClick = { inlineEditorController.format(CanvasFormattingAction.Italic) }
                    )
                    FormattingChipButton(
                        glyph = "•",
                        tooltip = "${CanvasFormattingAction.BulletList.label} (${CanvasFormattingAction.BulletList.shortcutHint})",
                        tooltipTheme = tooltipTheme,
                        theme = theme,
                        tag = CanvasTestTags.formatAction(CanvasFormattingAction.BulletList.name),
                        onClick = { inlineEditorController.format(CanvasFormattingAction.BulletList) }
                    )
                    FormattingChipButton(
                        glyph = "</>",
                        tooltip = "${CanvasFormattingAction.InlineCode.label} (${CanvasFormattingAction.InlineCode.shortcutHint})",
                        tooltipTheme = tooltipTheme,
                        theme = theme,
                        tag = CanvasTestTags.formatAction(CanvasFormattingAction.InlineCode.name),
                        onClick = { inlineEditorController.format(CanvasFormattingAction.InlineCode) }
                    )
                    FormattingChipButton(
                        glyph = "“",
                        tooltip = "${CanvasFormattingAction.Quote.label} (${CanvasFormattingAction.Quote.shortcutHint})",
                        tooltipTheme = tooltipTheme,
                        theme = theme,
                        tag = CanvasTestTags.formatAction(CanvasFormattingAction.Quote.name),
                        onClick = { inlineEditorController.format(CanvasFormattingAction.Quote) }
                    )

                    VerticalDivider(color = theme.cardBorder, modifier = Modifier.height(16.dp).padding(horizontal = 2.dp))

                    // Pop out to Markdown Source Drawer for code blocks, math, Mermaid, tables
                    EditorTooltip(text = "Open Markdown Source (code, math, Mermaid)", theme = tooltipTheme) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(theme.primary.copy(alpha = 0.12f))
                                .clickable { state.openSourceDrawer(singleNode.id) }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = "Markdown Source",
                                tint = theme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Markdown",
                                style = TextStyle(
                                    color = theme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .testTag(CanvasTestTags.NodeInspector)
                .shadow(12.dp, hudShape)
                .clip(hudShape)
                .border(1.dp, theme.cardBorder.copy(alpha = 0.8f), hudShape),
            color = theme.surface.copy(alpha = 0.95f),
            shape = hudShape
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Selection indicator badge
                Text(
                    text = singleNode?.shape?.name ?: "${selectedNodes.size} selected",
                    style = TextStyle(
                        color = theme.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                // Quick Edit & Markdown Source toggles for a single selected node
                if (singleNode != null) {
                    InspectorIconButton(
                        icon = if (isEditingSingle) Icons.Default.Check else Icons.Default.Edit,
                        tooltip = if (isEditingSingle) "Done Editing (Esc)" else "Edit Text (Enter)",
                        tint = if (isEditingSingle) theme.success else theme.primary,
                        tooltipTheme = tooltipTheme,
                        tag = CanvasTestTags.NodeInspectorEdit,
                        onClick = {
                            if (isEditingSingle) {
                                state.editingNodeId = null
                            } else {
                                state.closeSourceDrawer()
                                state.editingNodeId = singleNode.id
                            }
                        }
                    )

                    InspectorIconButton(
                        icon = Icons.Default.Code,
                        tooltip = if (isSourceDrawerOpen) "Close Markdown Source (Esc)" else "Markdown Source (Code, Math, Mermaid)",
                        tint = if (isSourceDrawerOpen) theme.primary else theme.textSecondary,
                        tooltipTheme = tooltipTheme,
                        tag = CanvasTestTags.NodeInspectorSource,
                        onClick = {
                            if (isSourceDrawerOpen) state.closeSourceDrawer()
                            else state.openSourceDrawer(singleNode.id)
                        }
                    )
                }

                VerticalDivider(color = theme.cardBorder, modifier = Modifier.height(18.dp))

                // Shape switcher (applies to 1 or N selected nodes)
                NodeShape.entries.forEach { shapeOption ->
                    val isSelected = sharedShape == shapeOption
                    EditorTooltip(text = "Shape: ${shapeOption.name}", theme = tooltipTheme) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .testTag(CanvasTestTags.inspectorShape(shapeOption.name))
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) theme.primary.copy(alpha = 0.2f)
                                    else Color.Transparent
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) theme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { state.updateSelectedNodesShape(shapeOption) },
                            contentAlignment = Alignment.Center
                        ) {
                            NodeShapeGlyph(
                                shape = shapeOption,
                                color = if (isSelected) theme.primary else theme.textSecondary
                            )
                        }
                    }
                }

                VerticalDivider(color = theme.cardBorder, modifier = Modifier.height(18.dp))

                // Inline Color Swatches
                NodeColor.entries.forEach { colorOption ->
                    val isSelected = sharedColor == colorOption
                    EditorTooltip(text = "Color: ${colorOption.label}", theme = tooltipTheme) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .testTag(CanvasTestTags.inspectorColor(colorOption.name))
                                .clip(CircleShape)
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) theme.textPrimary else theme.cardBorder.copy(alpha = 0.6f),
                                    shape = CircleShape
                                )
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(colorOption.accent(theme.isDark))
                                .clickable { state.updateSelectedNodesColor(colorOption) }
                        )
                    }
                }

                VerticalDivider(color = theme.cardBorder, modifier = Modifier.height(18.dp))

                // Z-Order: Bring to Front / Send to Back
                InspectorIconButton(
                    icon = Icons.Default.FlipToFront,
                    tooltip = "Bring to Front",
                    tint = theme.textSecondary,
                    tooltipTheme = tooltipTheme,
                    tag = CanvasTestTags.NodeInspectorFront,
                    onClick = state::bringSelectedToFront
                )

                InspectorIconButton(
                    icon = Icons.Default.FlipToBack,
                    tooltip = "Send to Back",
                    tint = theme.textSecondary,
                    tooltipTheme = tooltipTheme,
                    tag = CanvasTestTags.NodeInspectorBack,
                    onClick = state::sendSelectedToBack
                )

                // Duplicate
                InspectorIconButton(
                    icon = Icons.Default.ContentCopy,
                    tooltip = "Duplicate (Ctrl+D)",
                    tint = theme.textSecondary,
                    tooltipTheme = tooltipTheme,
                    tag = CanvasTestTags.NodeInspectorDuplicate,
                    onClick = { state.duplicateSelected() }
                )

                // Delete
                InspectorIconButton(
                    icon = Icons.Default.DeleteOutline,
                    tooltip = "Delete (Del)",
                    tint = NodeColor.Rose.accent(theme.isDark),
                    tooltipTheme = tooltipTheme,
                    tag = CanvasTestTags.NodeInspectorDelete,
                    onClick = state::deleteSelected
                )
            }
        }
    }
}

@Composable
private fun FormattingChipButton(
    glyph: String,
    tooltip: String,
    tooltipTheme: com.skaldoria.shared.ui.theme.SkaldoriaTheme,
    theme: PresentationTheme,
    tag: String,
    fontWeight: FontWeight = FontWeight.SemiBold,
    fontStyle: androidx.compose.ui.text.font.FontStyle = androidx.compose.ui.text.font.FontStyle.Normal,
    onClick: () -> Unit
) {
    EditorTooltip(text = tooltip, theme = tooltipTheme) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 26.dp, minHeight = 24.dp)
                .testTag(tag)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = glyph,
                style = TextStyle(
                    color = theme.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle
                )
            )
        }
    }
}

@Composable
private fun InspectorIconButton(
    icon: ImageVector,
    tooltip: String,
    tint: Color,
    tooltipTheme: com.skaldoria.shared.ui.theme.SkaldoriaTheme,
    tag: String,
    onClick: () -> Unit
) {
    EditorTooltip(text = tooltip, theme = tooltipTheme) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(26.dp)
                .testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltip,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/** Crisp 14dp vector glyph matching each [NodeShape] on the board. */
@Composable
private fun NodeShapeGlyph(
    shape: NodeShape,
    color: Color
) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val stroke = Stroke(width = 1.5f)
        val pad = 1.5f
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        when (shape) {
            NodeShape.Card -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(pad, pad),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = stroke
                )
                drawLine(
                    color = color,
                    start = Offset(pad, pad + h * 0.34f),
                    end = Offset(pad + w, pad + h * 0.34f),
                    strokeWidth = 1.2f
                )
            }
            NodeShape.Rectangle -> {
                drawRect(
                    color = color,
                    topLeft = Offset(pad, pad + 1f),
                    size = Size(w, h - 2f),
                    style = stroke
                )
            }
            NodeShape.Circle -> {
                drawCircle(
                    color = color,
                    radius = minOf(w, h) / 2f,
                    center = center,
                    style = stroke
                )
            }
            NodeShape.Diamond -> {
                val path = Path().apply {
                    moveTo(size.width / 2f, pad)
                    lineTo(size.width - pad, size.height / 2f)
                    lineTo(size.width / 2f, size.height - pad)
                    lineTo(pad, size.height / 2f)
                    close()
                }
                drawPath(path = path, color = color, style = stroke)
            }
            NodeShape.Cylinder -> {
                val ry = h * 0.2f
                drawOval(
                    color = color,
                    topLeft = Offset(pad, pad),
                    size = Size(w, ry * 2f),
                    style = stroke
                )
                val body = Path().apply {
                    moveTo(pad, pad + ry)
                    lineTo(pad, size.height - pad - ry)
                    arcTo(
                        rect = Rect(pad, size.height - pad - ry * 2f, size.width - pad, size.height - pad),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = -180f,
                        forceMoveTo = false
                    )
                    lineTo(size.width - pad, pad + ry)
                }
                drawPath(path = body, color = color, style = stroke)
            }
        }
    }
}
