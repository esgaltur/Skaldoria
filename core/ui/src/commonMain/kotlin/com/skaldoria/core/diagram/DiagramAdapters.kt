package com.skaldoria.core.diagram

/**
 * DIA-01/02/03: projects the state, class and ER models onto the shared graph layout pipeline
 * while preserving authentic UML compartments, state pseudo-states, ER entity tables, and
 * typed endpoint markers (hollow triangles, composition/aggregation diamonds, crow's feet).
 */
/** Separates a class or entity name from its member lines inside the plain-text fallback label. */
private const val LINE = "\n"

// ---------------------------------------------------------------- class

fun ClassDiagram.toFlowchart(): ParsedDiagram = ParsedDiagram(
    type = "class",
    direction = direction,
    nodes = classes.map { node ->
        DiagramNode(
            id = node.name,
            label = classLabel(node),
            shape = NodeShape.CLASS_BOX,
            showId = false,
            compartments = NodeCompartments.ClassBox(
                stereotype = node.annotation,
                name = node.name,
                attributes = node.attributes.map(::memberLabel),
                methods = node.methods.map(::memberLabel)
            )
        )
    },
    edges = relations.map { relation ->
        val (startMarker, endMarker) = classMarkers(relation.kind)
        DiagramEdge(
            fromId = relation.from,
            toId = relation.to,
            label = relationLabel(relation),
            isDashed = relation.isDashed,
            startMarker = startMarker,
            endMarker = endMarker
        )
    }
)

private fun classMarkers(kind: RelationKind): Pair<EdgeMarker, EdgeMarker> = when (kind) {
    RelationKind.INHERITANCE -> EdgeMarker.NONE to EdgeMarker.HOLLOW_TRIANGLE
    RelationKind.REALIZATION -> EdgeMarker.NONE to EdgeMarker.HOLLOW_TRIANGLE
    RelationKind.COMPOSITION -> EdgeMarker.FILLED_DIAMOND to EdgeMarker.NONE
    RelationKind.AGGREGATION -> EdgeMarker.HOLLOW_DIAMOND to EdgeMarker.NONE
    RelationKind.DEPENDENCY -> EdgeMarker.NONE to EdgeMarker.OPEN_ARROW
    RelationKind.ASSOCIATION -> EdgeMarker.NONE to EdgeMarker.ARROW
    RelationKind.LINK -> EdgeMarker.NONE to EdgeMarker.NONE
}

private fun classLabel(node: ClassNode): String = buildString {
    node.annotation?.let { append("«").append(it).append("»").append(LINE) }
    append(node.name)
    val members = node.attributes + node.methods
    if (members.isNotEmpty()) {
        append(LINE)
        append(members.joinToString(LINE) { memberLabel(it) })
    }
}

private fun memberLabel(member: ClassMember): String = buildString {
    append(member.visibility.symbol)
    append(member.name)
    member.type?.let { append(": ").append(it) }
}

private fun relationLabel(relation: ClassRelation): String? {
    val parts = mutableListOf<String>()
    relation.fromCardinality?.let { parts += it }
    relation.label?.let { parts += it }
    relation.toCardinality?.let { parts += it }
    return parts.joinToString(" ").ifBlank { null }
}

// ---------------------------------------------------------------- state

/**
 * A state machine, with `[*]` materialised as dedicated initial/terminal pseudo-state nodes.
 */
fun StateDiagram.toFlowchart(): ParsedDiagram {
    val nodes = mutableListOf<DiagramNode>()
    val groups = mutableListOf<DiagramGroup>()

    for (state in allStates()) {
        nodes += DiagramNode(
            id = state.id,
            label = state.label,
            showId = false,
            shape = when (state.kind) {
                StateKind.CHOICE -> NodeShape.DIAMOND
                StateKind.FORK, StateKind.JOIN -> NodeShape.STATE_BAR
                else -> NodeShape.ROUNDED_RECT
            }
        )
    }
    // A composite becomes a frame around its members, which is exactly MMD-10's mechanism.
    for (state in allStates().filter { it.children.isNotEmpty() }) {
        groups += DiagramGroup(
            id = state.id,
            title = state.label,
            nodeIds = state.children.map { it.id }
        )
    }

    val edges = mutableListOf<DiagramEdge>()
    var boundaryIndex = 0
    for (transition in transitions) {
        val from = transition.from ?: syntheticEndpoint(nodes, START_ID + boundaryIndex++, "●", NodeShape.STATE_START)
        val to = transition.to ?: syntheticEndpoint(nodes, END_ID + boundaryIndex++, "◉", NodeShape.STATE_END)
        edges += DiagramEdge(fromId = from, toId = to, label = transition.label)
    }

    return ParsedDiagram(
        type = "state",
        direction = direction,
        nodes = nodes,
        edges = edges,
        groups = groups
    )
}

private fun syntheticEndpoint(
    nodes: MutableList<DiagramNode>,
    id: String,
    glyph: String,
    shape: NodeShape
): String {
    nodes += DiagramNode(id = id, label = glyph, shape = shape, showId = false)
    return id
}

/** Reserved ids for `[*]`. Square brackets are not legal in a state identifier. */
private const val START_ID = "[start]"
private const val END_ID = "[end]"

// ------------------------------------------------------------------- ER

fun ErDiagram.toFlowchart(): ParsedDiagram = ParsedDiagram(
    type = "er",
    // Entity-relationship diagrams read best across the page, as Mermaid draws them.
    direction = FlowDirection.LR,
    nodes = entities.map { entity ->
        DiagramNode(
            id = entity.name,
            label = entityLabel(entity),
            shape = NodeShape.ER_ENTITY,
            showId = false,
            compartments = NodeCompartments.ErTable(
                name = entity.name,
                attributes = entity.attributes.map { attr ->
                    NodeCompartments.ErTable.ErRow(
                        type = attr.type,
                        name = attr.name,
                        keys = attr.keys
                    )
                }
            )
        )
    },
    edges = relationships.map { relation ->
        DiagramEdge(
            fromId = relation.from,
            toId = relation.to,
            label = relation.label,
            isDashed = !relation.isIdentifying,
            startMarker = erMarker(relation.fromCardinality),
            endMarker = erMarker(relation.toCardinality)
        )
    }
)

private fun erMarker(cardinality: ErCardinality): EdgeMarker = when (cardinality) {
    ErCardinality.EXACTLY_ONE -> EdgeMarker.ER_EXACTLY_ONE
    ErCardinality.ZERO_OR_ONE -> EdgeMarker.ER_ZERO_OR_ONE
    ErCardinality.ONE_OR_MORE -> EdgeMarker.ER_ONE_OR_MORE
    ErCardinality.ZERO_OR_MORE -> EdgeMarker.ER_ZERO_OR_MORE
}

private fun entityLabel(entity: ErEntity): String = buildString {
    append(entity.name)
    if (entity.attributes.isNotEmpty()) {
        append(LINE)
        append(
            entity.attributes.joinToString(LINE) { attribute ->
                buildString {
                    append(attribute.name)
                    append(": ").append(attribute.type)
                    if (attribute.keys.isNotEmpty()) append(" ").append(attribute.keys.joinToString(","))
                }
            }
        )
    }
}
