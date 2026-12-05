package codes.konstantin.containerinspector.layout

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphBoundsTest {

    @Test
    fun boundsCoverEveryBox() {
        val bounds = GraphBounds.of(
            listOf(
                GraphBounds.Box(100.0, 50.0, 150.0, 70.0),
                GraphBounds.Box(400.0, 300.0, 200.0, 70.0),
            )
        )
        assertEquals(GraphBounds(100.0, 50.0, 600.0, 370.0), bounds)
        assertEquals(350.0, bounds.centerX)
        assertEquals(210.0, bounds.centerY)
    }

    @Test
    fun smallGraphFitsAtFullZoomAndLargeGraphDoesNot() {
        val small = GraphBounds(0.0, 0.0, 500.0, 300.0)
        assertTrue(small.fitZoom(1000.0, 800.0, margin = 40.0) >= 1.0)

        // real-world-bundles with vendor services is tens of thousands of pixels wide
        val large = GraphBounds(0.0, 0.0, 98_000.0, 22_000.0)
        assertTrue(large.fitZoom(1000.0, 800.0, margin = 40.0) < GraphBounds.MIN_READABLE_ZOOM)
    }

    @Test
    fun fitZoomIsLimitedByTheTighterDimension() {
        val tall = GraphBounds(0.0, 0.0, 100.0, 2_000.0)
        assertEquals(800.0 / 2_080.0, tall.fitZoom(1000.0, 800.0, margin = 40.0))
    }
}
