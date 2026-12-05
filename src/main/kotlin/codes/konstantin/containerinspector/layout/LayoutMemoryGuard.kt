package codes.konstantin.containerinspector.layout

/**
 * Keeps the ELK layout from exhausting the IDE's heap. The plugin shares the heap with the whole IDE
 * (2 GB by default), and an OutOfMemoryError there breaks unrelated IDE threads too, so the layout is
 * only started when its estimated memory fits comfortably, and aborted if the heap runs low anyway.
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

    /** Never run ELK above these sizes, whatever the heap */
    const val MAX_NODES = 6000
    const val MAX_EDGES = 15000

    /** Abort a running layout when less than this share of the maximum heap is left */
    const val ABORT_BELOW_FREE_SHARE = 0.15

    /** Layouts estimated below this never abort for low heap: they cannot exhaust it, and the IDE may just not have collected garbage yet */
    const val SMALL_LAYOUT_BYTES = 64L * 1024 * 1024

    fun estimateBytes(nodes: Int, edges: Int): Long = nodes * BYTES_PER_NODE + edges * BYTES_PER_EDGE

    /**
     * Why the graph should not be laid out with ELK, or null if it may be
     */
    fun refusalReason(nodes: Int, edges: Int, freeHeapBytes: Long = freeHeapBytes()): String? {
        if (nodes > MAX_NODES) return "more than ${count(MAX_NODES)} services"
        if (edges > MAX_EDGES) return "more than ${count(MAX_EDGES)} dependencies"
        val needed = estimateBytes(nodes, edges)
        val allowed = (freeHeapBytes * FREE_HEAP_SHARE).toLong()
        if (needed > allowed) {
            return "an estimated ${needed / MB} MB of memory, but only ${allowed / MB} MB can be spared " +
                "(${freeHeapBytes / MB} MB of the IDE's heap is free)"
        }
        return null
    }

    /**
     * Heap that is not in use right now. This counts garbage that has not been collected yet as used,
     * which errs on the safe side.
     */
    fun freeHeapBytes(): Long {
        val runtime = Runtime.getRuntime()
        return (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())).coerceAtLeast(0)
    }

    /**
     * True when a running layout should stop because the heap is nearly full
     */
    fun isHeapLow(freeHeapBytes: Long = freeHeapBytes(), maxHeapBytes: Long = Runtime.getRuntime().maxMemory()): Boolean =
        freeHeapBytes < maxHeapBytes * ABORT_BELOW_FREE_SHARE

    /**
     * True when a running layout of this size should stop because the heap is nearly full
     */
    fun shouldAbort(
        nodes: Int,
        edges: Int,
        freeHeapBytes: Long = freeHeapBytes(),
        maxHeapBytes: Long = Runtime.getRuntime().maxMemory(),
    ): Boolean = estimateBytes(nodes, edges) >= SMALL_LAYOUT_BYTES && isHeapLow(freeHeapBytes, maxHeapBytes)

    private fun count(n: Int): String = String.format(java.util.Locale.US, "%,d", n)

    private const val MB = 1024 * 1024
}
