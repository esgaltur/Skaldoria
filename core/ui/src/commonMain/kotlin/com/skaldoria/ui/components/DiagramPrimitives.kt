package com.skaldoria.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.sp
import com.skaldoria.core.diagram.EdgeMarker
import com.skaldoria.core.theme.DesignTokens
import com.skaldoria.theme.PresentationTheme

/**
 * Shared primitives for diagram rendering: arrowheads, UML/ER markers, edge paths, and label boxes.
 *
 * This centralizes the divergent implementations that previously existed in
 * FlowchartGraphView and SequenceDiagramView, ensuring consistent arrow style,
 * dash patterns, and label appearance across all diagrams.
 */

/**
 * Draws an arrowhead at the given tip point, pointing in a cardinal direction.
 *
 * @param tip the arrow's tip position
 * @param direction 1f for right/down, -1f for left/up
 * @param isHorizontal if true, arrow points horizontally; if false, vertically
 */
fun DrawScope.drawArrowHead(
    tip: Offset,
    direction: Float,
    isHorizontal: Boolean,
    color: Color,
    length: Float = DesignTokens.DrawPrimitive.arrowheadLength,
    spread: Float = DesignTokens.DrawPrimitive.arrowheadSpread
) {
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        if (isHorizontal) {
            lineTo(tip.x - direction * length, tip.y - spread)
            lineTo(tip.x - direction * length, tip.y + spread)
        } else {
            lineTo(tip.x - spread, tip.y - direction * length)
            lineTo(tip.x + spread, tip.y - direction * length)
        }
        close()
    }
    drawPath(path, color)
}

/**
 * Draws a UML or ER endpoint marker anchored at [anchor] (touching a node border).
 *
 * @param anchor point where the edge meets the node border
 * @param inwardDir +1f or -1f along the flow axis pointing **away from the node** into the edge
 * @param isHorizontal true when the edge meets a vertical border (left/right)
 * @param marker the semantic marker to draw
 * @param color stroke/fill color for the marker
 * @param surfaceColor background color used to mask the line behind hollow markers
 */
fun DrawScope.drawEdgeMarker(
    anchor: Offset,
    inwardDir: Float,
    isHorizontal: Boolean,
    marker: EdgeMarker,
    color: Color,
    surfaceColor: Color
) {
    fun pt(along: Float, cross: Float): Offset =
        if (isHorizontal) Offset(anchor.x + inwardDir * along, anchor.y + cross)
        else Offset(anchor.x + cross, anchor.y + inwardDir * along)

    val stroke = Stroke(width = 2f, cap = StrokeCap.Round)

    when (marker) {
        EdgeMarker.NONE -> Unit

        EdgeMarker.ARROW ->
            // Arrow points INTO the node (opposite of inwardDir).
            drawArrowHead(anchor, -inwardDir, isHorizontal, color)

        EdgeMarker.OPEN_ARROW -> {
            val length = 10f
            val spread = 6f
            val wing1 = pt(length, -spread)
            val wing2 = pt(length, spread)
            drawLine(color, wing1, anchor, strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(color, wing2, anchor, strokeWidth = 2f, cap = StrokeCap.Round)
        }

        EdgeMarker.HOLLOW_TRIANGLE -> {
            val length = 12f
            val spread = 7f
            val path = Path().apply {
                moveTo(anchor.x, anchor.y)
                val p1 = pt(length, -spread)
                val p2 = pt(length, spread)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                close()
            }
            drawPath(path, surfaceColor)
            drawPath(path, color, style = stroke)
        }

        EdgeMarker.FILLED_DIAMOND, EdgeMarker.HOLLOW_DIAMOND -> {
            val halfLen = 7f
            val halfSpread = 5.5f
            val path = Path().apply {
                moveTo(anchor.x, anchor.y)
                val p1 = pt(halfLen, -halfSpread)
                val tip = pt(halfLen * 2f, 0f)
                val p2 = pt(halfLen, halfSpread)
                lineTo(p1.x, p1.y)
                lineTo(tip.x, tip.y)
                lineTo(p2.x, p2.y)
                close()
            }
            if (marker == EdgeMarker.FILLED_DIAMOND) {
                drawPath(path, color)
            } else {
                drawPath(path, surfaceColor)
                drawPath(path, color, style = stroke)
            }
        }

        EdgeMarker.ER_EXACTLY_ONE -> {
            drawLine(color, pt(5f, -6f), pt(5f, 6f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(color, pt(10f, -6f), pt(10f, 6f), strokeWidth = 2f, cap = StrokeCap.Round)
        }

        EdgeMarker.ER_ZERO_OR_ONE -> {
            drawLine(color, pt(5f, -6f), pt(5f, 6f), strokeWidth = 2f, cap = StrokeCap.Round)
            val c = pt(13f, 0f)
            drawCircle(surfaceColor, radius = 4f, center = c)
            drawCircle(color, radius = 4f, center = c, style = stroke)
        }

        EdgeMarker.ER_ONE_OR_MORE -> {
            val forkBase = pt(10f, 0f)
            drawLine(color, forkBase, pt(0f, -7f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(color, forkBase, pt(0f, 7f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(color, pt(11f, -6f), pt(11f, 6f), strokeWidth = 2f, cap = StrokeCap.Round)
        }

        EdgeMarker.ER_ZERO_OR_MORE -> {
            val forkBase = pt(10f, 0f)
            drawLine(color, forkBase, pt(0f, -7f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(color, forkBase, pt(0f, 7f), strokeWidth = 2f, cap = StrokeCap.Round)
            val c = pt(15f, 0f)
            drawCircle(surfaceColor, radius = 4f, center = c)
            drawCircle(color, radius = 4f, center = c, style = stroke)
        }
    }
}

/**
 * Draws a horizontal or vertical edge path with optional dashing.
 *
 * @param from start point
 * @param to end point
 * @param isDashed if true, applies a dashed line effect
 * @param dashPattern the dash array (e.g., [8f, 6f]); ignored if isDashed is false
 */
fun DrawScope.drawEdgePath(
    from: Offset,
    to: Offset,
    isDashed: Boolean,
    dashPattern: FloatArray = DesignTokens.DrawPrimitive.dashFlowchartEdge,
    color: Color,
    strokeWidth: Float = DesignTokens.DrawPrimitive.strokeWidth
) {
    val isHorizontal = kotlin.math.abs(to.y - from.y) < 0.01f
    val path = Path().apply {
        moveTo(from.x, from.y)
        if (isHorizontal) {
            val midX = (from.x + to.x) / 2f
            lineTo(midX, from.y)
            lineTo(midX, to.y)
        } else {
            val midY = (from.y + to.y) / 2f
            lineTo(from.x, midY)
            lineTo(to.x, midY)
        }
        lineTo(to.x, to.y)
    }
    val effect = if (isDashed) PathEffect.dashPathEffect(dashPattern) else null
    drawPath(path, color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, pathEffect = effect))
}

/**
 * Draws a label box (rounded rectangle with text) centered at the given position.
 *
 * @param center the center position of the label box
 * @param text the label text
 * @param measurer TextMeasurer for measuring the text
 * @param theme the presentation theme (provides colors)
 */
fun DrawScope.drawLabelChip(
    center: Offset,
    text: String,
    measurer: TextMeasurer,
    theme: PresentationTheme
) {
    if (text.isBlank()) return

    val layoutResult = measurer.measure(
        text = text,
        style = TextStyle(
            color = theme.primary,
            fontSize = DesignTokens.DiagramText.edgeLabelFontSize,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
        ),
        maxLines = 1
    )

    val boxWidth = layoutResult.size.width + DesignTokens.DrawPrimitive.edgeLabelBoxPadding
    val boxHeight = layoutResult.size.height + DesignTokens.DrawPrimitive.edgeLabelBoxVerticalPadding

    drawRect(
        color = theme.surfaceVariant,
        topLeft = Offset(center.x - boxWidth / 2f, center.y - boxHeight / 2f),
        size = androidx.compose.ui.geometry.Size(boxWidth, boxHeight)
    )
    translate(
        left = center.x - layoutResult.size.width / 2f,
        top = center.y - layoutResult.size.height / 2f
    ) { drawText(layoutResult) }
}

/**
 * Draws a sequence diagram message arrow (horizontal line with an arrowhead).
 *
 * @param startX x coordinate of the arrow's start
 * @param endX x coordinate of the arrow's end
 * @param y y coordinate (horizontal flow)
 * @param isDashed if true, applies dashing
 * @param color the line color
 */
fun DrawScope.drawSequenceMessageArrow(
    startX: Float,
    endX: Float,
    y: Float,
    isDashed: Boolean,
    color: Color
) {
    val direction = if (endX >= startX) 1f else -1f
    val tipX = endX - direction * (DesignTokens.Diagram.sequenceActivationWidth / 2f)

    drawLine(
        color = color,
        start = Offset(startX + direction * (DesignTokens.Diagram.sequenceActivationWidth / 2f), y),
        end = Offset(tipX, y),
        strokeWidth = 1.8f,
        cap = StrokeCap.Round,
        pathEffect = if (isDashed) PathEffect.dashPathEffect(DesignTokens.DrawPrimitive.dashSequenceMessage) else null
    )
    drawArrowHead(Offset(tipX, y), direction, isHorizontal = true, color, length = 9f, spread = 5.5f)
}
