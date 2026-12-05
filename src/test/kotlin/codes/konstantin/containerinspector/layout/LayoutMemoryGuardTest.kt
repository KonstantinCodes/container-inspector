package codes.konstantin.containerinspector.layout

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayoutMemoryGuardTest {

    private val mb = 1024L * 1024

    @Test
    fun realWorldBundlesFitsInATypicalIdeHeap() {
        // 1,046 services, 1,659 dependencies; an IDE with a 2 GB heap typically has about 1 GB free
        assertNull(LayoutMemoryGuard.refusalReason(1046, 1659, freeHeapBytes = 1024 * mb))
    }

    @Test
    fun theUsersHugeCaseIsRefusedInsteadOfExhaustingTheHeap() {
        // About 6,400 services with 13,645 dependencies took more than 384 MB in a standalone JVM
        assertNotNull(LayoutMemoryGuard.refusalReason(6400, 13645, freeHeapBytes = 1024 * mb))
        // Below the absolute caps the memory estimate decides
        val reason = LayoutMemoryGuard.refusalReason(5900, 13645, freeHeapBytes = 1024 * mb)
        assertNotNull(reason)
        assertTrue("MB" in reason, reason)
    }

    @Test
    fun absoluteCapsApplyWhateverTheHeap() {
        val plenty = 64L * 1024 * mb
        assertNotNull(LayoutMemoryGuard.refusalReason(LayoutMemoryGuard.MAX_NODES + 1, 10, plenty))
        assertNotNull(LayoutMemoryGuard.refusalReason(10, LayoutMemoryGuard.MAX_EDGES + 1, plenty))
        assertNull(LayoutMemoryGuard.refusalReason(LayoutMemoryGuard.MAX_NODES, LayoutMemoryGuard.MAX_EDGES, plenty))
    }

    @Test
    fun estimateGrowsWithNodesAndEdges() {
        assertTrue(LayoutMemoryGuard.estimateBytes(100, 200) < LayoutMemoryGuard.estimateBytes(200, 200))
        assertTrue(LayoutMemoryGuard.estimateBytes(100, 200) < LayoutMemoryGuard.estimateBytes(100, 400))
    }

    @Test
    fun aRunningLayoutStopsWhenTheHeapIsNearlyFull() {
        assertTrue(LayoutMemoryGuard.isHeapLow(freeHeapBytes = 100 * mb, maxHeapBytes = 2048 * mb))
        assertFalse(LayoutMemoryGuard.isHeapLow(freeHeapBytes = 800 * mb, maxHeapBytes = 2048 * mb))
        assertTrue(LayoutMemoryGuard.shouldAbort(4000, 5000, freeHeapBytes = 100 * mb, maxHeapBytes = 2048 * mb))
    }

    @Test
    fun smallLayoutsNeverAbortForLowHeap() {
        // A busy IDE can be low on free heap only because garbage has not been collected yet
        assertFalse(LayoutMemoryGuard.shouldAbort(9, 6, freeHeapBytes = 100 * mb, maxHeapBytes = 2048 * mb))
    }

    @Test
    fun countsInReasonsDoNotDependOnTheLocale() {
        val reason = LayoutMemoryGuard.refusalReason(LayoutMemoryGuard.MAX_NODES + 1, 10, 64L * 1024 * mb)
        assertTrue("6,000" in reason!!, reason)
    }
}
