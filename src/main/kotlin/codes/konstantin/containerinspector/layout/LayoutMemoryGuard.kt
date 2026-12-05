package codes.konstantin.containerinspector.layout

import java.util.Locale

/**
 * Keeps the ELK layout from exhausting the IDE's heap. The plugin shares the heap with the whole IDE
 * (2 GB by default), and an OutOfMemoryError there breaks unrelated IDE threads too, so the layout is
 * only started on its own when the view is within the user's limits and its estimated memory fits
 * comfortably, and aborted if the heap runs low anyway. The user can always decide to lay out a view anyway.
 */
object LayoutMemoryGuard {

    /**
     * Estimated peak heap per node and per edge, from measuring the sample apps with the fast settings.
     * Long edges become chains of dummy nodes in ELK, so edges dominate. The numbers are upper bounds
     * (large-flat: 5,060 nodes and 15,212 edges needed about 1.4 GB).
     */
    const val BYTES_PER_NODE = 40L * 1024
    const val BYTES_PER_EDGE = 90L * 1024

    /** Use at most this share of the free heap for the estimate (the estimate itself is about twice the measured need) */
    const val FREE_HEAP_SHARE = 0.5

    /** Default limits for the hierarchical layout; users can change them in the settings */
    const val DEFAULT_MAX_SERVICES = 6000
    const val DEFAULT_MAX_DEPENDENCIES = 15000

    /** Raised limits are rounded up to the next multiple of these, so a slightly larger view still fits */
    const val SERVICES_STEP = 1000
    const val DEPENDENCIES_STEP = 5000

    /** Abort a running layout when less than this share of the maximum heap is left */
    const val ABORT_BELOW_FREE_SHARE = 0.15

    /** Layouts estimated below this never abort for low heap: they cannot exhaust it, and the IDE may just not have collected garbage yet */
    const val SMALL_LAYOUT_BYTES = 64L * 1024 * 1024

    /** Measured: about 1 second per 1,000 dependencies on the sample apps (large-flat: 15,212 in 14 s) */
    private const val MS_PER_DEPENDENCY = 1.0

    data class Limits(val maxServices: Int, val maxDependencies: Int) {
        companion object {
            val DEFAULT = Limits(DEFAULT_MAX_SERVICES, DEFAULT_MAX_DEPENDENCIES)
        }
    }

    /**
     * What we know about laying out a view before starting
     */
    data class Check(
        val services: Int,
        val dependencies: Int,
        val limits: Limits,
        val neededBytes: Long,
        val freeHeapBytes: Long,
        val maxHeapBytes: Long = maxHeapBytes(),
    ) {
        val overLimits: Boolean get() = services > limits.maxServices || dependencies > limits.maxDependencies

        /** The estimate fits in the share of the free heap we are willing to use */
        val memoryFits: Boolean get() = neededBytes <= (freeHeapBytes * FREE_HEAP_SHARE).toLong()

        /** Even the IDE's whole heap is smaller than the estimate */
        val exceedsWholeHeap: Boolean get() = neededBytes > maxHeapBytes

        /** The layout is only started without asking when both hold */
        val allowed: Boolean get() = !overLimits && memoryFits

        /** Limits that cover this view, never lower than the current ones */
        val raisedLimits: Limits get() = raiseLimits(limits, services, dependencies)

        val estimatedSeconds: Int get() = estimateSeconds(dependencies)
    }

    fun estimateBytes(nodes: Int, edges: Int): Long = nodes * BYTES_PER_NODE + edges * BYTES_PER_EDGE

    fun estimateSeconds(edges: Int): Int = (edges * MS_PER_DEPENDENCY / 1000).toInt().coerceAtLeast(1)

    fun check(
        nodes: Int,
        edges: Int,
        limits: Limits,
        freeHeapBytes: Long = freeHeapBytes(),
        maxHeapBytes: Long = maxHeapBytes(),
    ): Check = Check(nodes, edges, limits, estimateBytes(nodes, edges), freeHeapBytes, maxHeapBytes)

    /**
     * Limits that cover a view of this size with some headroom (the next full step above it).
     * A limit that already covers the view is kept as it is.
     */
    fun raiseLimits(limits: Limits, nodes: Int, edges: Int): Limits = Limits(
        maxServices = if (nodes <= limits.maxServices) limits.maxServices else roundUp(nodes, SERVICES_STEP),
        maxDependencies = if (edges <= limits.maxDependencies) limits.maxDependencies else roundUp(edges, DEPENDENCIES_STEP),
    )

    private fun roundUp(value: Int, step: Int): Int = (value / step + 1) * step

    /**
     * Heap that is not in use right now. This counts garbage that has not been collected yet as used,
     * which errs on the safe side.
     */
    fun freeHeapBytes(): Long {
        val runtime = Runtime.getRuntime()
        return (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())).coerceAtLeast(0)
    }

    fun maxHeapBytes(): Long = Runtime.getRuntime().maxMemory()

    /**
     * True when a running layout should stop because the heap is nearly full
     */
    fun isHeapLow(freeHeapBytes: Long = freeHeapBytes(), maxHeapBytes: Long = maxHeapBytes()): Boolean =
        freeHeapBytes < maxHeapBytes * ABORT_BELOW_FREE_SHARE

    /**
     * True when a running layout of this size should stop because the heap is nearly full.
     * This applies whatever limits the user chose.
     */
    fun shouldAbort(
        nodes: Int,
        edges: Int,
        freeHeapBytes: Long = freeHeapBytes(),
        maxHeapBytes: Long = maxHeapBytes(),
    ): Boolean = estimateBytes(nodes, edges) >= SMALL_LAYOUT_BYTES && isHeapLow(freeHeapBytes, maxHeapBytes)

    fun count(n: Int): String = String.format(Locale.US, "%,d", n)

    fun count(n: Long): String = String.format(Locale.US, "%,d", n)

    fun megabytes(bytes: Long): String = "${count(bytes / (1024 * 1024))} MB"
}
