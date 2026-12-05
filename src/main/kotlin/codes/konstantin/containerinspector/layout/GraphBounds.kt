package codes.konstantin.containerinspector.layout

import kotlin.math.max
import kotlin.math.min

/**
 * Bounding box of a laid-out graph, used to decide where the view starts after a layout
 */
data class GraphBounds(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {

    data class Box(val x: Double, val y: Double, val width: Double, val height: Double)

    val width: Double get() = maxX - minX
    val height: Double get() = maxY - minY
    val centerX: Double get() = (minX + maxX) / 2
    val centerY: Double get() = (minY + maxY) / 2

    /**
     * The zoom at which the whole graph, plus [margin] on each side, fits a viewport of the given size
     */
    fun fitZoom(viewportWidth: Double, viewportHeight: Double, margin: Double): Double {
        val zoomX = viewportWidth / (width + 2 * margin)
        val zoomY = viewportHeight / (height + 2 * margin)
        return min(zoomX, zoomY)
    }

    companion object {
        /** Below this zoom the node labels are too small to read, so the view centres instead of fitting */
        const val MIN_READABLE_ZOOM = 0.5

        fun of(boxes: List<Box>): GraphBounds {
            require(boxes.isNotEmpty()) { "Cannot compute bounds of an empty graph" }
            var minX = Double.MAX_VALUE
            var minY = Double.MAX_VALUE
            var maxX = -Double.MAX_VALUE
            var maxY = -Double.MAX_VALUE
            for (box in boxes) {
                minX = min(minX, box.x)
                minY = min(minY, box.y)
                maxX = max(maxX, box.x + box.width)
                maxY = max(maxY, box.y + box.height)
            }
            return GraphBounds(minX, minY, maxX, maxY)
        }
    }
}
