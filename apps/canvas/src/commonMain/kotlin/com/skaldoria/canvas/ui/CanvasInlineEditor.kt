package com.skaldoria.canvas.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.skaldoria.shared.ui.formatting.MarkdownFormatter

/** Formatting commands exposed in the inline WYSIWYG bar and keyboard shortcuts. */
enum class CanvasFormattingAction(val label: String, val shortcutHint: String) {
    Heading("Heading", "Ctrl+Shift+2"),
    Bold("Bold", "Ctrl+B"),
    Italic("Italic", "Ctrl+I"),
    BulletList("Bullet List", "Ctrl+Shift+8"),
    InlineCode("Inline Code", "Ctrl+E"),
    Quote("Quote", "Ctrl+Shift+Q"),
    Strikethrough("Strikethrough", "Ctrl+Shift+X")
}

/**
 * Applies [action] to [value] using the shared [MarkdownFormatter] from `:skaldoria-shared-ui`.
 */
fun applyCanvasFormatting(
    value: TextFieldValue,
    action: CanvasFormattingAction
): TextFieldValue = when (action) {
    CanvasFormattingAction.Heading -> MarkdownFormatter.toggleHeader2(value)
    CanvasFormattingAction.Bold -> MarkdownFormatter.toggleBold(value)
    CanvasFormattingAction.Italic -> MarkdownFormatter.toggleItalic(value)
    CanvasFormattingAction.BulletList -> MarkdownFormatter.toggleList(value)
    CanvasFormattingAction.InlineCode -> MarkdownFormatter.toggleCode(value)
    CanvasFormattingAction.Quote -> MarkdownFormatter.toggleQuote(value)
    CanvasFormattingAction.Strikethrough -> MarkdownFormatter.toggleStrikethrough(value)
}

/**
 * Handles inline rich-text formatting shortcuts (`Ctrl/Cmd+B`, `I`, `E`, `Shift+1/2/3/8/X/Q`),
 * `Escape`, and `Ctrl/Cmd+Enter` to finish editing while typing inside a node or the Markdown Source Drawer.
 */
fun handleInlineFormattingKey(
    event: KeyEvent,
    currentValue: () -> TextFieldValue,
    onApply: (TextFieldValue) -> Unit,
    onFinishEditing: () -> Unit
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.Escape) {
        onFinishEditing()
        return true
    }
    val cmd = event.isCtrlPressed || event.isMetaPressed
    if (!cmd) return false

    val updated: TextFieldValue = when {
        event.key == Key.Enter -> {
            onFinishEditing()
            return true
        }
        event.key == Key.B && !event.isShiftPressed -> MarkdownFormatter.toggleBold(currentValue())
        event.key == Key.I && !event.isShiftPressed -> MarkdownFormatter.toggleItalic(currentValue())
        event.key == Key.E && !event.isShiftPressed -> MarkdownFormatter.toggleCode(currentValue())
        event.key == Key.X && event.isShiftPressed -> MarkdownFormatter.toggleStrikethrough(currentValue())
        event.key == Key.One && event.isShiftPressed -> MarkdownFormatter.toggleHeader1(currentValue())
        event.key == Key.Two && event.isShiftPressed -> MarkdownFormatter.toggleHeader2(currentValue())
        event.key == Key.Three && event.isShiftPressed -> MarkdownFormatter.toggleHeader3(currentValue())
        event.key == Key.Eight && event.isShiftPressed -> MarkdownFormatter.toggleList(currentValue())
        event.key == Key.Q && event.isShiftPressed -> MarkdownFormatter.toggleQuote(currentValue())
        else -> return false
    }
    onApply(updated)
    return true
}

/**
 * Smart list continuation on Enter:
 * - Pressing Enter after `- item` continues with `- ` on the new line.
 * - Pressing Enter after `1. item` continues with `2. ` on the new line.
 * - Pressing Enter on an empty bullet (`- ` or `1. `) exits the list cleanly.
 */
fun applySmartListContinuation(
    previous: TextFieldValue,
    next: TextFieldValue
): TextFieldValue {
    // Only intervene when a single newline was inserted at a collapsed cursor.
    if (!previous.selection.collapsed || !next.selection.collapsed) return next
    if (next.text.length != previous.text.length + 1) return next
    val insertPos = previous.selection.start
    if (next.selection.start != insertPos + 1) return next
    if (next.text.getOrNull(insertPos) != '\n') return next

    val lineStart = previous.text.lastIndexOf('\n', insertPos - 1) + 1
    val prevLineBeforeCaret = previous.text.substring(lineStart, insertPos)
    val indent = prevLineBeforeCaret.takeWhile { it == ' ' || it == '\t' }
    val trimmed = prevLineBeforeCaret.drop(indent.length)

    // Checklist continuation (`- [ ] ` / `- [x] `)
    val checklistMatch = CHECKLIST_REGEX.matchEntire(trimmed)
    if (checklistMatch != null) {
        val body = checklistMatch.groupValues[1]
        return if (body.isBlank()) {
            exitEmptyListLine(previous.text, lineStart, insertPos)
        } else {
            insertListPrefix(next.text, insertPos + 1, "$indent- [ ] ")
        }
    }

    // Unordered bullet continuation (`- `, `* `, `+ `)
    val unorderedMatch = UNORDERED_REGEX.matchEntire(trimmed)
    if (unorderedMatch != null) {
        val bullet = unorderedMatch.groupValues[1]
        val body = unorderedMatch.groupValues[2]
        return if (body.isBlank()) {
            exitEmptyListLine(previous.text, lineStart, insertPos)
        } else {
            insertListPrefix(next.text, insertPos + 1, "$indent$bullet ")
        }
    }

    // Ordered list continuation (`1. `, `2. `, ...)
    val orderedMatch = ORDERED_REGEX.matchEntire(trimmed)
    if (orderedMatch != null) {
        val num = orderedMatch.groupValues[1].toIntOrNull() ?: return next
        val body = orderedMatch.groupValues[2]
        return if (body.isBlank()) {
            exitEmptyListLine(previous.text, lineStart, insertPos)
        } else {
            insertListPrefix(next.text, insertPos + 1, "$indent${num + 1}. ")
        }
    }

    return next
}

private fun exitEmptyListLine(previousText: String, lineStart: Int, insertPos: Int): TextFieldValue {
    val updated = previousText.substring(0, lineStart) + previousText.substring(insertPos)
    return TextFieldValue(updated, TextRange(lineStart))
}

private fun insertListPrefix(textWithNewline: String, afterNewlinePos: Int, prefix: String): TextFieldValue {
    val updated = textWithNewline.substring(0, afterNewlinePos) + prefix + textWithNewline.substring(afterNewlinePos)
    val newCursor = afterNewlinePos + prefix.length
    return TextFieldValue(updated, TextRange(newCursor))
}

private val CHECKLIST_REGEX = Regex("""^-\s+\[[ xX]]\s+(.*)$""")
private val UNORDERED_REGEX = Regex("""^([-*+])\s+(.*)$""")
private val ORDERED_REGEX = Regex("""^(\d+)\.\s+(.*)$""")

/**
 * Connects the floating formatting bar in [CanvasNodeInspector] to the currently focused
 * inline node editor without coupling [CanvasState] to Compose's [TextFieldValue].
 */
class CanvasInlineEditorController {
    private var activeNodeId: String? = null
    private var applyActionHandler: ((CanvasFormattingAction) -> Unit)? = null

    fun attach(nodeId: String, onFormat: (CanvasFormattingAction) -> Unit) {
        activeNodeId = nodeId
        applyActionHandler = onFormat
    }

    fun detach(nodeId: String) {
        if (activeNodeId == nodeId) {
            activeNodeId = null
            applyActionHandler = null
        }
    }

    fun format(action: CanvasFormattingAction): Boolean {
        val handler = applyActionHandler ?: return false
        handler(action)
        return true
    }
}
