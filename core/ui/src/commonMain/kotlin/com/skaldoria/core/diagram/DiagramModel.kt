package com.skaldoria.core.diagram

/**
 * The graph model every box-and-arrow diagram is laid out from.
 *
 * **Why this lives in `core/` and not beside the renderer.** These declarations sat in
 * `ui/components/MermaidDiagramCanvas.kt`, so `core/diagram` — `FlowchartScene`, and later the
 * DIA-01/02/03 adapters — had to import *upwards* from `ui.components` to name the very types
 * it produces. That is the dependency arrow pointing the wrong way, in the one package whose
 * stated property (DIA-06) is that it carries no UI. Nothing here needs Compose: it is ids,
 * labels, shapes and edges. Moving it makes `ui` depend on `core` and never the reverse, which
 * is also what lets the layout engine and the adapters be unit-tested without a UI toolkit.
 *
 * The renderer's own concerns — how a shape is drawn, what a node card looks like — stay in
 * `ui/components`, where they belong.
 */

/**
 * Parsed diagram model for native Compose visualization of Mermaid flowcharts,
 * sequence diagrams, and architecture graphs.
 */
data class DiagramNode(
    val id: String,
    val label: String,
    val shape: NodeShape = NodeShape.ROUNDED_RECT,
    /**
     * Whether to print the id beneath the label.
     *
     * It disambiguates a flowchart node whose label differs from its id. For the adapted types
     * it is either redundant — a class box already leads with the class name — or an internal
     * detail: a state diagram's `[*]` becomes a synthetic node whose id leaked onto the slide
     * as `[start]0` until this existed.
     */
    val showId: Boolean = true,
    /** Structured compartments for UML class boxes and ER entity tables. */
    val compartments: NodeCompartments? = null
)

/**
 * Structured compartments carried by UML class boxes and ER entity tables.
 *
 * [DiagramNode.label] remains populated for search, accessibility, and tests, while the renderer
 * uses these compartments to draw ruled UML sections and ER key badges.
 */
sealed interface NodeCompartments {
    data class ClassBox(
        val stereotype: String?,
        val name: String,
        val attributes: List<String>,
        val methods: List<String>
    ) : NodeCompartments

    data class ErTable(
        val name: String,
        val attributes: List<ErRow>
    ) : NodeCompartments {
        data class ErRow(
            val type: String,
            val name: String,
            val keys: List<String>
        )
    }
}

/**
 * Node shapes the parsers and adapters actively emit.
 */
enum class NodeShape {
    ROUNDED_RECT,
    CIRCLE,
    DIAMOND,
    /** `A[(Label)]` — a datastore. */
    DATABASE,
    /** State diagram `[*]` initial solid circle. */
    STATE_START,
    /** State diagram `[*]` terminal bullseye. */
    STATE_END,
    /** State diagram `<<fork>>` / `<<join>>` synchronization bar. */
    STATE_BAR,
    /** UML 3-compartment class box. */
    CLASS_BOX,
    /** ER database entity table card. */
    ER_ENTITY
}

/** Endpoint markers drawn at either end of a [DiagramEdge]. */
enum class EdgeMarker {
    NONE,
    /** Filled triangle arrowhead (`-->`, `-.->`). */
    ARROW,
    /** Open V-arrowhead for UML dependency (`..>`). */
    OPEN_ARROW,
    /** Hollow triangle for UML inheritance (`<|--`) and realization (`<|..`). */
    HOLLOW_TRIANGLE,
    /** Filled diamond for UML composition (`*--`). */
    FILLED_DIAMOND,
    /** Hollow diamond for UML aggregation (`o--`). */
    HOLLOW_DIAMOND,
    /** ER `||` — exactly one (double perpendicular bars). */
    ER_EXACTLY_ONE,
    /** ER `o|` / `|o` — zero or one (circle + bar). */
    ER_ZERO_OR_ONE,
    /** ER `}|` / `|{` — one or more (bar + crow's foot). */
    ER_ONE_OR_MORE,
    /** ER `}o` / `o{` — zero or more (circle + crow's foot). */
    ER_ZERO_OR_MORE
}

data class DiagramEdge(
    val fromId: String,
    val toId: String,
    val label: String? = null,
    val isDashed: Boolean = false,
    val startMarker: EdgeMarker = EdgeMarker.NONE,
    val endMarker: EdgeMarker = EdgeMarker.ARROW
)

/**
 * A `subgraph … end` cluster: a titled frame drawn around the nodes declared inside it.
 *
 * Nested subgraphs are flattened — a node belongs to the innermost group that declared it —
 * because the layered layout has no notion of nested containers. The frame still reads
 * correctly; only the nesting relationship is lost.
 */
data class DiagramGroup(
    val id: String,
    val title: String,
    val nodeIds: List<String>
)

data class ParsedDiagram(
    val type: String, // "flowchart", "sequence", "graph"
    /** DIA-08: all four Mermaid directions, not just the two an axis flag could express. */
    val direction: FlowDirection = FlowDirection.DEFAULT,
    val nodes: List<DiagramNode>,
    val edges: List<DiagramEdge>,
    val groups: List<DiagramGroup> = emptyList(),
    /** DIA-07: declared `classDef` / `class` / `style` / `linkStyle`, resolved per node and edge. */
    val styling: DiagramStyling = DiagramStyling.EMPTY
) {
    /** Kept so every existing renderer call site reads the same; now derived, not stored. */
    val isHorizontal: Boolean get() = direction.isHorizontal
}
