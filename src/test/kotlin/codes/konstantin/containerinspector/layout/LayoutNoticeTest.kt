package codes.konstantin.containerinspector.layout

import codes.konstantin.containerinspector.layout.LayoutMemoryGuard.Limits
import codes.konstantin.containerinspector.layout.LayoutNotice.Kind
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayoutNoticeTest {

    private val mb = 1024L * 1024

    @Test
    fun overTheLimitsOffersToRaiseThemToFitTheView() {
        val check = LayoutMemoryGuard.check(6400, 13645, Limits.DEFAULT, freeHeapBytes = 8192 * mb, maxHeapBytes = 8192 * mb)
        val notice = LayoutNotice(Kind.NOT_STARTED, check)
        assertTrue(notice.raisesLimits)
        assertEquals("Raise limits to 7,000 services / 15,000 dependencies and lay out", notice.actionText)
        assertTrue("6,400 services and 13,645 dependencies" in notice.text, notice.text)
        assertTrue("may take up to about 13 s" in notice.text, notice.text)
        assertFalse(notice.suggestMoreMemory)
    }

    @Test
    fun whenTheEstimateDoesNotFitTheNoticeSaysSoAndPointsToTheMemorySettings() {
        val check = LayoutMemoryGuard.check(6400, 13645, Limits.DEFAULT, freeHeapBytes = 700 * mb, maxHeapBytes = 2048 * mb)
        val notice = LayoutNotice(Kind.NOT_STARTED, check)
        assertTrue(notice.suggestMoreMemory)
        assertFalse("whole heap" in notice.text, notice.text)
        assertTrue("700 MB of the IDE's heap is free" in notice.text, notice.text)
        assertTrue("Change Memory Settings" in notice.text, notice.text)
        // The user can still decide to try
        assertTrue(notice.raisesLimits)
    }

    @Test
    fun withinTheLimitsButShortOnMemoryTheUserCanLayOutAnyway() {
        val check = LayoutMemoryGuard.check(4087, 4935, Limits.DEFAULT, freeHeapBytes = 700 * mb)
        val notice = LayoutNotice(Kind.NOT_STARTED, check)
        assertFalse(notice.raisesLimits)
        assertEquals("Lay out anyway", notice.actionText)
    }

    @Test
    fun afterRunningOutOfMemoryTheLimitsStayAndTheNoticeOffersMoreMemory() {
        val raised = Limits(7000, 15000)
        val check = LayoutMemoryGuard.check(6400, 13645, raised, freeHeapBytes = 8192 * mb, maxHeapBytes = 8192 * mb)
        for (kind in listOf(Kind.HEAP_RAN_LOW, Kind.OUT_OF_MEMORY)) {
            val notice = LayoutNotice(kind, check)
            assertTrue(notice.suggestMoreMemory)
            assertFalse(notice.raisesLimits)
            assertEquals("Try again", notice.actionText)
            assertTrue("Change Memory Settings" in notice.text, notice.text)
            assertTrue("limits were kept" in notice.text, notice.text)
        }
    }

    @Test
    fun aViewThatCannotFitInTheWholeHeapSaysItWillVeryLikelyFail() {
        // huge: 20,110 services, 61,811 dependencies with a 2 GB IDE heap
        val check = LayoutMemoryGuard.check(20110, 61811, Limits.DEFAULT, freeHeapBytes = 1200 * mb, maxHeapBytes = 2048 * mb)
        val notice = LayoutNotice(Kind.NOT_STARTED, check)
        assertTrue(check.exceedsWholeHeap)
        assertTrue("whole heap (2,048 MB)" in notice.text, notice.text)
        // Still the user's decision
        assertEquals("Raise limits to 21,000 services / 65,000 dependencies and lay out", notice.actionText)
    }

    @Test
    fun whenMemorySettingsAreUnavailableTheTextSaysWhereTheHeapIsSet() {
        val text = LayoutNotice.memorySettingsUnavailableText(2048 * mb)
        assertTrue("2,048 MB" in text, text)
        assertTrue("-Xmx" in text, text)
        assertTrue(".vmoptions" in text, text)
    }
}
