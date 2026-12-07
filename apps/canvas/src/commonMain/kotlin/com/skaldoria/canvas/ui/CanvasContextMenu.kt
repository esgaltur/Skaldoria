package com.skaldoria.canvas.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skaldoria.canvas.model.CanvasNode
import com.skaldoria.canvas.model.CanvasPoint
import com.skaldoria.canvas.model.EdgeStyle
import com.skaldoria.canvas.model.NodeShape
import com.skaldoria.canvas.state.CanvasState
import com.skaldoria.theme.PresentationTheme
import kotlin.math.roundToInt

/** Target surface where the right-click context menu was triggered. */
sealed interface CanvasContextMenuTarget {
    val screenPosition: CanvasPoint

    data class EmptyCanvas(
        override val screenPosition: CanvasPoint,
        val canvasPosition: CanvasPoint
    ) : CanvasContextMenuTarget

    data class Node(
        override val screenPosition: CanvasPoint,
        val nodeId: String
    ) : CanvasContextMenuTarget

    data class Edge(
        override val screenPosition: CanvasPoint,
        val edgeId: String
    ) : CanvasContextMenuTarget
}

/**
 * Right-click context menu anchored at the pointer position for empty canvas, nodes, and edges.
 */
@Composable
fun CanvasContextMenu(
    target: CanvasContextMenuTarget?,
    state: CanvasState,
    theme: PresentationTheme,
    screenWidth: Float,
    screenHeight: Float,
    onDismiss: () -> Unit
) {
    if (target == null) return

    Box(
        modifier = Modifier.offset {
            IntOffset(target.screenPosition.x.roundToInt(), target.screenPosition.y.roundToInt())
        }
    ) {
        DropdownMenu(
            expanded = true,
            onDismissRequest = onDismiss,
            modifier = Modifier.testTag(CanvasTestTags.ContextMenu)
        ) {
            when (target) {
                is CanvasContextMenuTarget.EmptyCanvas -> {
                    NodeShape.entries.forEach { shape ->
                        DropdownMenuItem(
                            text = { Text("Add ${shape.name}", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = theme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                val centeredPos = CanvasPoint(
                                    target.canvasPosition.x - CanvasNode.DEFAULT_WIDTH / 2f,
                                    target.canvasPosition.y - CanvasNode.DEFAULT_HEIGHT / 2f
                                )
                                state.addNode(centeredPos, shape = shape, startEditing = true)
                                onDismiss()
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Select All (Ctrl+A)", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        enabled = state.nodes.isNotEmpty(),
                        onClick = {
                            state.selectAll()
                            onDismiss()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Fit All Cards", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        onClick = {
                            state.zoomToFit(screenWidth, screenHeight)
                            onDismiss()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Reset View (100%)", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        onClick = {
                            state.resetViewport()
                            onDismiss()
                        }
                    )
                }

                is CanvasContextMenuTarget.Node -> {
                    val selectedCount = state.selectedNodeIds.size
                    val singleSelected = selectedCount == 1
                    val suffix = if (selectedCount > 1) " ($selectedCount)" else ""

                    if (singleSelected) {
                        val isEditing = state.editingNodeId == target.nodeId
                        DropdownMenuItem(
                            text = { Text(if (isEditing) "Done Editing (Esc)" else "Edit Text (Enter)", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isEditing) Icons.Default.Check else Icons.Default.Edit,
                                    contentDescription = null,
                                    tint = theme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                if (isEditing) {
                                    state.editingNodeId = null
                                } else {
                                    state.closeSourceDrawer()
                                    state.editingNodeId = target.nodeId
                                }
                                onDismiss()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Markdown Source", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Code,
                                    contentDescription = null,
                                    tint = theme.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                state.openSourceDrawer(target.nodeId)
                                onDismiss()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Duplicate$suffix (Ctrl+D)", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        onClick = {
                            state.duplicateSelected()
                            onDismiss()
                        }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Bring to Front", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.FlipToFront, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        onClick = {
                            state.bringSelectedToFront()
                            onDismiss()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Send to Back", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.FlipToBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        onClick = {
                            state.sendSelectedToBack()
                            onDismiss()
                        }
                    )
                    val destructiveColor = com.skaldoria.canvas.model.NodeColor.Rose.accent(theme.isDark)
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Delete$suffix (Del)", fontSize = 13.sp, color = destructiveColor) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = destructiveColor,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        onClick = {
                            state.deleteSelected()
                            onDismiss()
                        }
                    )
                }

                is CanvasContextMenuTarget.Edge -> {
                    val edge = state.edges.find { it.id == target.edgeId }
                    if (edge != null) {
                        val destructiveColor = com.skaldoria.canvas.model.NodeColor.Rose.accent(theme.isDark)
                        EdgeStyle.entries.forEach { style ->
                            val isCurrent = edge.style == style
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${style.name} Line",
                                        fontSize = 13.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isCurrent) Icons.Default.Check else Icons.Default.Timeline,
                                        contentDescription = null,
                                        tint = if (isCurrent) theme.primary else theme.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    state.updateEdgeStyle(edge.id, style)
                                    onDismiss()
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Delete Edge (Del)", fontSize = 13.sp, color = destructiveColor) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = destructiveColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = {
                                state.deleteEdge(edge.id)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}
