package codes.konstantin.containerinspector.layout

import org.eclipse.elk.alg.layered.options.CrossingMinimizationStrategy
import org.eclipse.elk.alg.layered.options.CycleBreakingStrategy
import org.eclipse.elk.alg.layered.options.FixedAlignment
import org.eclipse.elk.alg.layered.options.GraphCompactionStrategy
import org.eclipse.elk.alg.layered.options.InteractiveReferencePoint
import org.eclipse.elk.alg.layered.options.LayeredOptions
import org.eclipse.elk.alg.layered.options.LayeringStrategy
import org.eclipse.elk.alg.layered.options.NodePlacementStrategy
import org.eclipse.elk.alg.layered.options.OrderingStrategy
import org.eclipse.elk.alg.layered.options.SelfLoopDistributionStrategy
import org.eclipse.elk.alg.layered.options.SelfLoopOrderingStrategy
import org.eclipse.elk.alg.layered.options.WrappingStrategy
import org.eclipse.elk.core.RecursiveGraphLayoutEngine
import org.eclipse.elk.core.math.ElkPadding
import org.eclipse.elk.core.options.CoreOptions
import org.eclipse.elk.core.options.Direction
import org.eclipse.elk.core.options.EdgeRouting
import org.eclipse.elk.core.options.HierarchyHandling
import org.eclipse.elk.core.util.IElkProgressMonitor
import org.eclipse.elk.core.util.NullElkProgressMonitor
import org.eclipse.elk.graph.ElkEdge
import org.eclipse.elk.graph.ElkNode
import org.eclipse.elk.graph.util.ElkGraphUtil
import java.util.concurrent.CancellationException

/**
 * Adapter for Eclipse Layout Kernel (ELK) to compute graph layouts
 */
class ElkLayoutAdapter {

    data class NodeLayout(
        val id: String,
        val x: Double,
        val y: Double,
        val width: Double,
        val height: Double
    )

    data class GroupLayout(
        val groupId: String,
        val x: Double,
        val y: Double,
        val width: Double,
        val height: Double
    )

    data class EdgeLayout(
        val fromId: String,
        val toId: String,
        val points: List<Point>
    )

    data class Point(val x: Double, val y: Double)

    data class LayoutResult(
        val nodes: List<NodeLayout>,
        val edges: List<EdgeLayout>,
        val groups: List<GroupLayout>,
        val totalWidth: Double,
        val totalHeight: Double
    )

    data class GroupInput(
        val id: String,
        val nodeIds: List<String>
    )

    /**
     * Knobs that trade layout quality for speed. [forNodeCount] picks the profile:
     * graphs up to [LARGE_GRAPH_THRESHOLD] nodes keep the original high-quality settings,
     * larger ones use cheaper crossing minimisation and node placement.
     */
    data class Tuning(
        val thoroughness: Int,
        val nodePlacement: NodePlacementStrategy,
        /** PREFER_EDGES keeps the input order but sorts nodes with a quadratic insertion sort */
        val modelOrder: OrderingStrategy,
        /** Brandes-Köpf alignment; BALANCED averages four candidate layouts, NONE takes the narrowest */
        val bkAlignment: FixedAlignment = FixedAlignment.BALANCED,
        val edgeRouting: EdgeRouting = EdgeRouting.ORTHOGONAL,
    ) {
        companion object {
            val QUALITY = Tuning(
                thoroughness = 127,
                nodePlacement = NodePlacementStrategy.NETWORK_SIMPLEX,
                modelOrder = OrderingStrategy.PREFER_EDGES,
            )
            val FAST = Tuning(
                thoroughness = 7,
                nodePlacement = NodePlacementStrategy.BRANDES_KOEPF,
                modelOrder = OrderingStrategy.NONE,
            )

            fun forNodeCount(nodeCount: Int): Tuning = if (nodeCount > LARGE_GRAPH_THRESHOLD) FAST else QUALITY
        }
    }

    /**
     * Compute layout using ELK's layered algorithm
     *
     * @param monitor lets the caller cancel a running layout (ELK checks it between its phases)
     */
    fun computeLayout(
        nodes: List<NodeInput>,
        edges: List<EdgeInput>,
        groups: List<GroupInput> = emptyList(),
        tuning: Tuning = Tuning.forNodeCount(nodes.size),
        monitor: IElkProgressMonitor = NullElkProgressMonitor(),
    ): LayoutResult {
        while (!layoutLock.tryLock(50, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            if (monitor.isCanceled) throw CancellationException("Layout was cancelled")
        }
        try {
            return computeLayoutLocked(nodes, edges, groups, tuning, monitor)
        } finally {
            layoutLock.unlock()
        }
    }

    private fun computeLayoutLocked(
        nodes: List<NodeInput>,
        edges: List<EdgeInput>,
        groups: List<GroupInput>,
        tuning: Tuning,
        monitor: IElkProgressMonitor,
    ): LayoutResult {
        // Create ELK graph
        val graph = ElkGraphUtil.createGraph()
        applyLayeredOptions(graph, tuning)

        // Root-only options
        graph.setProperty(LayeredOptions.EDGE_ROUTING_SELF_LOOP_DISTRIBUTION, SelfLoopDistributionStrategy.EQUALLY)
        graph.setProperty(LayeredOptions.EDGE_ROUTING_SELF_LOOP_ORDERING, SelfLoopOrderingStrategy.STACKED)
        graph.setProperty(LayeredOptions.CROSSING_MINIMIZATION_SEMI_INTERACTIVE, false)
        graph.setProperty(LayeredOptions.CONSIDER_MODEL_ORDER_STRATEGY, tuning.modelOrder)
        // Disable compaction to prevent "Invalid hitboxes" errors
        graph.setProperty(LayeredOptions.COMPACTION_POST_COMPACTION_STRATEGY, GraphCompactionStrategy.NONE)
        graph.setProperty(LayeredOptions.WRAPPING_STRATEGY, WrappingStrategy.OFF)
        // Hierarchical layout for groups
        graph.setProperty(CoreOptions.HIERARCHY_HANDLING, HierarchyHandling.INCLUDE_CHILDREN)
        graph.setProperty(LayeredOptions.INTERACTIVE_REFERENCE_POINT, InteractiveReferencePoint.TOP_LEFT)

        // Create group containers first (as parent ElkNodes)
        val groupContainers = mutableMapOf<String, ElkNode>()
        val nodeToGroup = mutableMapOf<String, String>()

        groups.forEach { groupInput ->
            val groupNode = ElkGraphUtil.createNode(graph)
            groupNode.identifier = groupInput.id

            // Configure as container, with the same layered configuration as the root
            groupNode.setProperty(CoreOptions.NODE_LABELS_PADDING, ElkPadding(10.0, 10.0, 10.0, 10.0))
            groupNode.setProperty(CoreOptions.PADDING, ElkPadding(20.0, 20.0, 20.0, 20.0))
            applyLayeredOptions(groupNode, tuning)

            groupContainers[groupInput.id] = groupNode

            // Track which nodes belong to which group
            groupInput.nodeIds.forEach { nodeId ->
                nodeToGroup[nodeId] = groupInput.id
            }
        }

        // Create ELK nodes with port constraints
        val elkNodes = mutableMapOf<String, ElkNode>()
        nodes.forEach { nodeInput ->
            // Determine parent: either a group container or the root graph
            val parent = nodeToGroup[nodeInput.id]?.let { groupContainers[it] } ?: graph

            val elkNode = ElkGraphUtil.createNode(parent)
            elkNode.identifier = nodeInput.id
            elkNode.width = nodeInput.width
            elkNode.height = nodeInput.height

            // Configure node-specific options for better layout
            elkNode.setProperty(LayeredOptions.PORT_CONSTRAINTS,
                org.eclipse.elk.core.options.PortConstraints.FIXED_SIDE)
            elkNode.setProperty(LayeredOptions.PORT_ALIGNMENT_DEFAULT,
                org.eclipse.elk.core.options.PortAlignment.CENTER)

            // Create ports for cleaner edge attachment
            // South port for outgoing edges
            val southPort = ElkGraphUtil.createPort(elkNode)
            southPort.setProperty(CoreOptions.PORT_SIDE, org.eclipse.elk.core.options.PortSide.SOUTH)
            southPort.setProperty(CoreOptions.PORT_BORDER_OFFSET, -5.0)
            southPort.x = nodeInput.width / 2 - 2.5
            southPort.y = nodeInput.height
            southPort.width = 5.0
            southPort.height = 5.0

            // North port for incoming edges
            val northPort = ElkGraphUtil.createPort(elkNode)
            northPort.setProperty(CoreOptions.PORT_SIDE, org.eclipse.elk.core.options.PortSide.NORTH)
            northPort.setProperty(CoreOptions.PORT_BORDER_OFFSET, -5.0)
            northPort.x = nodeInput.width / 2 - 2.5
            northPort.y = 0.0
            northPort.width = 5.0
            northPort.height = 5.0

            elkNodes[nodeInput.id] = elkNode
        }

        // Create ELK edges with port connections
        val elkEdges = mutableListOf<Pair<ElkEdge, EdgeInput>>()
        edges.forEach { edgeInput ->
            val source = elkNodes[edgeInput.fromId]
            val target = elkNodes[edgeInput.toId]

            if (source != null && target != null) {
                // Determine the correct container for the edge
                val sourceParent = source.parent
                val targetParent = target.parent

                // If both nodes are in the same group, create edge in that group
                // Otherwise create edge in the root graph
                val edgeContainer = if (sourceParent == targetParent && sourceParent != graph) {
                    sourceParent
                } else {
                    graph
                }

                val elkEdge = ElkGraphUtil.createEdge(edgeContainer)

                // Connect to south port of source (outgoing)
                val sourcePorts = source.ports.filter {
                    it.getProperty(CoreOptions.PORT_SIDE) == org.eclipse.elk.core.options.PortSide.SOUTH
                }
                if (sourcePorts.isNotEmpty()) {
                    elkEdge.sources.add(sourcePorts.first())
                } else {
                    elkEdge.sources.add(source)
                }

                // Connect to north port of target (incoming)
                val targetPorts = target.ports.filter {
                    it.getProperty(CoreOptions.PORT_SIDE) == org.eclipse.elk.core.options.PortSide.NORTH
                }
                if (targetPorts.isNotEmpty()) {
                    elkEdge.targets.add(targetPorts.first())
                } else {
                    elkEdge.targets.add(target)
                }

                elkEdges.add(elkEdge to edgeInput)
            }
        }

        // Run layout algorithm
        // ELK recurses deeply on big graphs (huge sample app: StackOverflowError on a normal thread)
        runWithLargeStack { RecursiveGraphLayoutEngine().layout(graph, monitor) }
        if (monitor.isCanceled) {
            throw CancellationException("Layout was cancelled")
        }

        // Helper function to get absolute position (including parent offset)
        fun getAbsolutePosition(node: ElkNode): Pair<Double, Double> {
            var x = node.x
            var y = node.y
            var parent = node.parent
            while (parent != null && parent != graph) {
                x += parent.x
                y += parent.y
                parent = parent.parent
            }
            return x to y
        }

        // Extract node results with absolute positions
        val nodeLayouts = elkNodes.map { (id, elkNode) ->
            val (absX, absY) = getAbsolutePosition(elkNode)
            NodeLayout(
                id = id,
                x = absX,
                y = absY,
                width = elkNode.width,
                height = elkNode.height
            )
        }

        // Extract group results
        val groupLayouts = groupContainers.map { (id, groupNode) ->
            GroupLayout(
                groupId = id,
                x = groupNode.x,
                y = groupNode.y,
                width = groupNode.width,
                height = groupNode.height
            )
        }

        val edgeLayouts = elkEdges.map { (elkEdge, edgeInput) ->
            val points = mutableListOf<Point>()

            // Get the container offset for edge bendpoints
            val edgeContainer = elkEdge.containingNode
            var containerOffsetX = 0.0
            var containerOffsetY = 0.0
            if (edgeContainer != graph) {
                var parent = edgeContainer
                while (parent != null && parent != graph) {
                    containerOffsetX += parent.x
                    containerOffsetY += parent.y
                    parent = parent.parent
                }
            }

            // Add source point with absolute position
            val sourceNode = elkNodes[edgeInput.fromId]
            if (sourceNode != null) {
                val (absX, absY) = getAbsolutePosition(sourceNode)
                points.add(Point(
                    absX + sourceNode.width / 2,
                    absY + sourceNode.height
                ))
            }

            // Add bend points from ELK with container offset applied
            elkEdge.sections.forEach { section ->
                section.bendPoints.forEach { bendPoint ->
                    points.add(Point(
                        bendPoint.x + containerOffsetX,
                        bendPoint.y + containerOffsetY
                    ))
                }
            }

            // Add target point with absolute position
            val targetNode = elkNodes[edgeInput.toId]
            if (targetNode != null) {
                val (absX, absY) = getAbsolutePosition(targetNode)
                points.add(Point(
                    absX + targetNode.width / 2,
                    absY
                ))
            }

            EdgeLayout(
                fromId = edgeInput.fromId,
                toId = edgeInput.toId,
                points = points
            )
        }

        return LayoutResult(
            nodes = nodeLayouts,
            edges = edgeLayouts,
            groups = groupLayouts,
            totalWidth = graph.width,
            totalHeight = graph.height
        )
    }

    /**
     * Layered-algorithm options shared by the root graph and every group container
     */
    private fun applyLayeredOptions(node: ElkNode, tuning: Tuning) {
        node.setProperty(CoreOptions.ALGORITHM, "org.eclipse.elk.layered")
        node.setProperty(CoreOptions.DIRECTION, Direction.DOWN)
        node.setProperty(CoreOptions.EDGE_ROUTING, tuning.edgeRouting)

        // Spacing configuration for clean appearance - prevent edge overlaps
        node.setProperty(CoreOptions.SPACING_NODE_NODE, 60.0)
        node.setProperty(CoreOptions.SPACING_EDGE_NODE, 40.0)
        node.setProperty(CoreOptions.SPACING_EDGE_EDGE, 20.0)
        node.setProperty(CoreOptions.SPACING_EDGE_LABEL, 5.0)
        node.setProperty(LayeredOptions.SPACING_NODE_NODE_BETWEEN_LAYERS, 120.0)
        node.setProperty(LayeredOptions.SPACING_EDGE_NODE_BETWEEN_LAYERS, 30.0)
        node.setProperty(LayeredOptions.SPACING_EDGE_EDGE_BETWEEN_LAYERS, 25.0)

        // Crossing minimisation and node placement: the expensive part, tuned by graph size
        node.setProperty(LayeredOptions.CROSSING_MINIMIZATION_STRATEGY, CrossingMinimizationStrategy.LAYER_SWEEP)
        node.setProperty(LayeredOptions.THOROUGHNESS, tuning.thoroughness)
        node.setProperty(LayeredOptions.NODE_PLACEMENT_STRATEGY, tuning.nodePlacement)
        node.setProperty(LayeredOptions.NODE_PLACEMENT_BK_FIXED_ALIGNMENT, tuning.bkAlignment)

        // Layer assignment and cycle breaking
        node.setProperty(LayeredOptions.LAYERING_STRATEGY, LayeringStrategy.NETWORK_SIMPLEX)
        node.setProperty(LayeredOptions.CYCLE_BREAKING_STRATEGY, CycleBreakingStrategy.GREEDY)

        // Edges
        node.setProperty(LayeredOptions.PRIORITY_STRAIGHTNESS, 10)
        node.setProperty(LayeredOptions.MERGE_EDGES, false)
        node.setProperty(LayeredOptions.MERGE_HIERARCHY_EDGES, false)
    }

    private fun runWithLargeStack(block: () -> Unit) {
        var failure: Throwable? = null
        val thread = Thread(null, {
            try {
                block()
            } catch (e: Throwable) {
                failure = e
            }
        }, "Container Inspector layout", LAYOUT_THREAD_STACK_SIZE)
        thread.isDaemon = true
        thread.start()
        thread.join()
        failure?.let { throw it }
    }

    companion object {
        /** Above this many nodes the layout switches to [Tuning.FAST] */
        const val LARGE_GRAPH_THRESHOLD = 300

        /** One layout at a time: a superseded layout must finish cancelling before the next one allocates */
        private val layoutLock = java.util.concurrent.locks.ReentrantLock()

        /** Stack for the layout thread; only reserved address space until ELK actually recurses that deep */
        private const val LAYOUT_THREAD_STACK_SIZE = 512L * 1024 * 1024
    }

    data class NodeInput(
        val id: String,
        val width: Double,
        val height: Double
    )

    data class EdgeInput(
        val fromId: String,
        val toId: String
    )
}
