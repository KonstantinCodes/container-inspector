package codes.konstantin.containerinspector.layout

import codes.konstantin.containerinspector.layout.LayoutMemoryGuard.Limits
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayoutMemoryGuardTest {

    private val mb = 1024L * 1024
    private val defaults = Limits.DEFAULT

    @Test
    fun realWorldBundlesIsLaidOutWithoutAsking() {
        // 1,046 services, 1,659 dependencies; an IDE with a 2 GB heap typically has about 1 GB free
        assertTrue(LayoutMemoryGuard.check(1046, 1659, defaults, freeHeapBytes = 1024 * mb).allowed)
    }

    @Test
    fun theUsersHugeCaseIsOverTheDefaultLimits() {
        // About 6,400 services with 13,645 dependencies took about 1 GB in a standalone JVM
        val check = LayoutMemoryGuard.check(6400, 13645, defaults, freeHeapBytes = 1024 * mb)
        assertTrue(check.overLimits)
        assertFalse(check.memoryFits)
        assertFalse(check.allowed)
    }

    @Test
    fun withinTheLimitsTheMemoryEstimateDecides() {
        val check = LayoutMemoryGuard.check(5900, 13645, defaults, freeHeapBytes = 1024 * mb)
        assertFalse(check.overLimits)
        assertFalse(check.allowed)
        assertTrue(LayoutMemoryGuard.check(5900, 13645, defaults, freeHeapBytes = 8192 * mb).allowed)
    }

    @Test
    fun theUsersLimitsApplyWhateverTheHeap() {
        val plenty = 64L * 1024 * mb
        val limits = Limits(maxServices = 500, maxDependencies = 800)
        assertFalse(LayoutMemoryGuard.check(501, 10, limits, plenty).allowed)
        assertFalse(LayoutMemoryGuard.check(10, 801, limits, plenty).allowed)
        assertTrue(LayoutMemoryGuard.check(500, 800, limits, plenty).allowed)
    }

    @Test
    fun raisedLimitsCoverTheViewWithHeadroom() {
        assertEquals(Limits(7000, 15000), LayoutMemoryGuard.raiseLimits(defaults, 6400, 13645))
        assertEquals(Limits(6000, 20000), LayoutMemoryGuard.raiseLimits(defaults, 5060, 15212))
        // Exactly on a step still gets headroom
        assertEquals(Limits(8000, 15000), LayoutMemoryGuard.raiseLimits(defaults, 7000, 100))
        assertEquals(Limits(21000, 65000), LayoutMemoryGuard.raiseLimits(defaults, 20110, 61811))
    }

    @Test
    fun raisingNeverLowersALimit() {
        val generous = Limits(50000, 200000)
        assertEquals(generous, LayoutMemoryGuard.raiseLimits(generous, 6400, 13645))
    }

    @Test
    fun raisedLimitsLetTheViewThroughUnlessMemoryIsShort() {
        val check = LayoutMemoryGuard.check(6400, 13645, defaults, freeHeapBytes = 8192 * mb)
        assertFalse(check.allowed)
        val again = LayoutMemoryGuard.check(6400, 13645, check.raisedLimits, freeHeapBytes = 8192 * mb)
        assertTrue(again.allowed)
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
    fun countsDoNotDependOnTheLocale() {
        assertEquals("6,000", LayoutMemoryGuard.count(6000))
        assertEquals("1,024 MB", LayoutMemoryGuard.megabytes(1024 * mb))
    }
}
