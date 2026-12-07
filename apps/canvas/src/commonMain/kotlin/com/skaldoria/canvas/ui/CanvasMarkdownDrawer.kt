package com.skaldoria.canvas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.canvas.model.CanvasNode
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.theme.PresentationTheme

/** Reusable Markdown block snippets for power users authoring code, math, Mermaid, or tables. */
private data class DrawerSnippet(
    val id: String,
    val label: String,
    val template: String
)

private val DRAWER_SNIPPETS = listOf(
    DrawerSnippet(
        id = "code",
        label = "+ Code",
        template = "```kotlin\n// code here\n```"
    ),
    DrawerSnippet(
        id = "math",
        label = "+ Math",
        template = "\$\$\nE = mc^2\n\$\$"
    ),
    DrawerSnippet(
        id = "mermaid",
        label = "+ Mermaid",
        template = "```mermaid\ngraph LR\n  A[Start] --> B[End]\n```"
    ),
    DrawerSnippet(
        id = "table",
        label = "+ Table",
        template = "| Column A | Column B |\n| --- | --- |\n| Value 1 | Value 2 |"
    ),
    DrawerSnippet(
        id = "checklist",
        label = "+ Tasks",
        template = "- [ ] First task\n- [ ] Second task"
    ),
    DrawerSnippet(
        id = "metric",
        label = "+ Metric",
        template = "::metric[99.9% | Uptime]"
    )
)

/**
 * Optional slide-over Markdown Source Drawer for comfortably editing rich Markdown blocks
 * (fenced code, LaTeX math, Mermaid diagrams, tables) while the selected node previews live
 * on the spatial board.
 */
@Composable
fun CanvasMarkdownDrawer(
    node: CanvasNode,
    state: CanvasState,
    theme: PresentationTheme,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val drawerShape = RoundedCornerShape(14.dp)
    val focusRequester = remember { FocusRequester() }
    var textValue by remember(node.id) {
        mutableStateOf(TextFieldValue(node.markdown, TextRange(node.markdown.length)))
    }

    // Keep local TextFieldValue in sync when undo/redo or external state updates the node.
    LaunchedEffect(node.id, node.markdown) {
        if (textValue.text != node.markdown) {
            val clamped = textValue.selection.end.coerceIn(0, node.markdown.length)
            textValue = TextFieldValue(node.markdown, TextRange(clamped))
        }
    }

    LaunchedEffect(node.id) {
        runCatching { focusRequester.requestFocus() }
    }

    fun applyValue(updated: TextFieldValue) {
        textValue = updated
        if (updated.text != node.markdown) {
            state.updateNodeMarkdown(node.id, updated.text)
        }
    }

    fun insertSnippet(template: String) {
        val current = textValue
        val before = current.text.substring(0, current.selection.min)
        val after = current.text.substring(current.selection.max)
        val leadingNewline = if (before.isNotEmpty() && !before.endsWith("\n")) "\n\n" else ""
        val trailingNewline = if (after.isNotEmpty() && !after.startsWith("\n")) "\n\n" else ""
        val inserted = "$leadingNewline$template$trailingNewline"
        val newText = before + inserted + after
        val newCursor = before.length + leadingNewline.length + template.length
        applyValue(TextFieldValue(newText, TextRange(newCursor)))
        runCatching { focusRequester.requestFocus() }
    }

    val sourceTransformation = remember(theme) {
        CanvasMarkdownVisualTransformation(
            theme = theme,
            cursorIndex = 0,
            isVisualMode = false
        )
    }

    Surface(
        modifier = modifier
            .width(380.dp)
            .fillMaxHeight()
            .testTag(CanvasTestTags.MarkdownDrawer)
            .shadow(16.dp, drawerShape)
            .clip(drawerShape)
            .border(1.dp, theme.cardBorder.copy(alpha = 0.8f), drawerShape),
        color = theme.surface.copy(alpha = 0.96f),
        shape = drawerShape
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drawer Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Markdown Source",
                        style = TextStyle(
                            color = theme.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(theme.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = node.shape.name,
                            style = TextStyle(
                                color = theme.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(26.dp)
                        .testTag(CanvasTestTags.MarkdownDrawerClose)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Markdown Source (Esc)",
                        tint = theme.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            HorizontalDivider(color = theme.cardBorder.copy(alpha = 0.5f))

            // Quick Insert Snippets Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DRAWER_SNIPPETS.forEach { snippet ->
                    Box(
                        modifier = Modifier
                            .testTag(CanvasTestTags.drawerSnippet(snippet.id))
                            .clip(RoundedCornerShape(6.dp))
                            .background(theme.surfaceVariant.copy(alpha = 0.55f))
                            .border(1.dp, theme.cardBorder.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .clickable { insertSnippet(snippet.template) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = snippet.label,
                            style = TextStyle(
                                color = theme.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }
            }

            HorizontalDivider(color = theme.cardBorder.copy(alpha = 0.35f))

            // Syntax-Highlighted Markdown Editor
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                if (textValue.text.isEmpty()) {
                    Text(
                        text = "Write Markdown, fenced code blocks, LaTeX math, Mermaid diagrams, or tables...\n\nLive preview updates directly on the board.",
                        style = TextStyle(
                            color = theme.textMuted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    )
                }
                BasicTextField(
                    value = textValue,
                    onValueChange = { next ->
                        applyValue(applySmartListContinuation(textValue, next))
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(focusRequester)
                        .testTag(CanvasTestTags.MarkdownDrawerInput)
                        .onPreviewKeyEvent { event ->
                            handleInlineFormattingKey(
                                event = event,
                                currentValue = { textValue },
                                onApply = ::applyValue,
                                onFinishEditing = onClose
                            )
                        },
                    textStyle = TextStyle(
                        color = theme.textPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 18.sp
                    ),
                    cursorBrush = SolidColor(theme.primary),
                    visualTransformation = sourceTransformation
                )
            }

            HorizontalDivider(color = theme.cardBorder.copy(alpha = 0.35f))

            // Subtle Footer Hint
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ctrl+B Bold · Ctrl+I Italic · Ctrl+E Code",
                    style = TextStyle(color = theme.textMuted, fontSize = 10.sp)
                )
                Text(
                    text = "Esc to close",
                    style = TextStyle(color = theme.textMuted, fontSize = 10.sp)
                )
            }
        }
    }
}
