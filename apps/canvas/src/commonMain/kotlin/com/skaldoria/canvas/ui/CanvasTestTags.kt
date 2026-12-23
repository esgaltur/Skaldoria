package com.skaldoria.canvas.ui

/** Stable semantics identifiers for desktop UI automation and accessibility tooling. */
object CanvasTestTags {
    const val Workspace = "canvas-workspace"
    const val PresentButton = "canvas-present"
    const val PresentationShield = "canvas-presentation-shield"
    const val PresentationProgress = "canvas-presentation-progress"
    const val NodeInspector = "canvas-node-inspector"
    const val NodeInspectorEdit = "canvas-node-inspector-edit"
    const val NodeInspectorSource = "canvas-node-inspector-source"
    const val NodeInspectorDuplicate = "canvas-node-inspector-duplicate"
    const val NodeInspectorFront = "canvas-node-inspector-front"
    const val NodeInspectorBack = "canvas-node-inspector-back"
    const val NodeInspectorDelete = "canvas-node-inspector-delete"
    const val FormattingBar = "canvas-formatting-bar"
    const val MarkdownDrawer = "canvas-markdown-drawer"
    const val MarkdownDrawerInput = "canvas-markdown-drawer-input"
    const val MarkdownDrawerClose = "canvas-markdown-drawer-close"
    const val ContextMenu = "canvas-context-menu"
    const val ZoomReset = "canvas-zoom-reset"

    fun node(nodeId: String): String = "canvas-node-$nodeId"
    fun taskCheckbox(nodeId: String, taskIndex: Int): String = "canvas-task-$nodeId-$taskIndex"
    fun nodeEditor(nodeId: String): String = "canvas-node-editor-$nodeId"
    fun nodeInlineInput(nodeId: String): String = "canvas-node-inline-input-$nodeId"
    fun port(nodeId: String, portName: String): String = "canvas-port-$nodeId-${portName.lowercase()}"
    fun inspectorShape(shapeName: String): String = "canvas-inspector-shape-${shapeName.lowercase()}"
    fun inspectorColor(colorName: String): String = "canvas-inspector-color-${colorName.lowercase()}"
    fun formatAction(actionName: String): String = "canvas-format-${actionName.lowercase()}"
    fun drawerSnippet(snippetName: String): String = "canvas-drawer-snippet-${snippetName.lowercase()}"
}
