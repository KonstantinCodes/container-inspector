package codes.konstantin.containerinspector.layout

import org.eclipse.elk.core.util.BasicProgressMonitor
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ElkLayoutAdapterTest {

    private fun chainGraph(size: Int): Pair<List<ElkLayoutAdapter.NodeInput>, List<ElkLayoutAdapter.EdgeInput>> {
        val nodes = (0 until size).map { ElkLayoutAdapter.NodeInput("s$it", 150.0, 70.0) }
        val edges = (1 until size).map { ElkLayoutAdapter.EdgeInput("s${(it - 1) / 2}", "s$it") }
        return nodes to edges
    }

    @Test
    fun smallGraphsKeepTheQualitySettingsAndLargeOnesUseTheFastOnes() {
        assertEquals(ElkLayoutAdapter.Tuning.QUALITY, ElkLayoutAdapter.Tuning.forNodeCount(ElkLayoutAdapter.LARGE_GRAPH_THRESHOLD))
        assertEquals(ElkLayoutAdapter.Tuning.FAST, ElkLayoutAdapter.Tuning.forNodeCount(ElkLayoutAdapter.LARGE_GRAPH_THRESHOLD + 1))
    }

    @Test
    fun everyNodeIsPlacedWithoutOverlapAndInsideTheGraph() {
        for (tuning in listOf(ElkLayoutAdapter.Tuning.QUALITY, ElkLayoutAdapter.Tuning.FAST)) {
            val (nodes, edges) = chainGraph(31)
            val result = ElkLayoutAdapter().computeLayout(nodes, edges, listOf(ElkLayoutAdapter.GroupInput("group_a", listOf("s1", "s3", "s4"))), tuning)

            assertEquals(nodes.map { it.id }.toSet(), result.nodes.map { it.id }.toSet())
            assertEquals(edges.size, result.edges.size)
            result.nodes.forEach { node ->
                assertTrue(node.x >= 0 && node.y >= 0, "$tuning: ${node.id} at negative position")
                assertTrue(node.x + node.width <= result.totalWidth && node.y + node.height <= result.totalHeight, "$tuning: ${node.id} outside the graph")
            }
            for (a in result.nodes) for (b in result.nodes) {
                if (a.id < b.id) {
                    val overlaps = a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height
                    assertTrue(!overlaps, "$tuning: ${a.id} overlaps ${b.id}")
                }
            }
        }
    }

    @Test
    fun aCancelledLayoutStops() {
        val (nodes, edges) = chainGraph(50)
        val cancelled = object : BasicProgressMonitor() {
            override fun isCanceled() = true
        }
        assertFailsWith<CancellationException> {
            ElkLayoutAdapter().computeLayout(nodes, edges, monitor = cancelled)
        }
    }
}
