package codes.konstantin.containerinspector.layout

import codes.konstantin.containerinspector.layout.LayoutMemoryGuard.count
import codes.konstantin.containerinspector.layout.LayoutMemoryGuard.megabytes

/**
 * Why a view is shown as a grid instead of the hierarchical layout, and what the user can do about it
 */
data class LayoutNotice(val kind: Kind, val check: LayoutMemoryGuard.Check) {

    enum class Kind {
        /** Not started: over the user's limits or the memory estimate does not fit */
        NOT_STARTED,
        /** Started, but stopped because the IDE's heap ran low */
        HEAP_RAN_LOW,
        /** Started, but ran out of memory */
        OUT_OF_MEMORY,
        /** Started, but failed for another reason */
        FAILED,
    }

    private val size get() = "${count(check.services)} services and ${count(check.dependencies)} dependencies"

    /** The memory estimate does not fit, or the heap already ran out once */
    val suggestMoreMemory: Boolean
        get() = kind == Kind.HEAP_RAN_LOW || kind == Kind.OUT_OF_MEMORY || !check.memoryFits

    /** The view is larger than the user's limits, so the main action raises them */
    val raisesLimits: Boolean get() = check.overLimits

    val actionText: String
        get() = when {
            raisesLimits -> {
                val raised = check.raisedLimits
                "Raise limits to ${count(raised.maxServices)} services / ${count(raised.maxDependencies)} dependencies and lay out"
            }
            kind == Kind.NOT_STARTED -> "Lay out anyway"
            else -> "Try again"
        }

    val text: String
        get() {
            val lines = mutableListOf<String>()
            // A `when` with an else branch: an exhaustive `when` over the enum compiles to a Kotlin stdlib
            // helper that the IDE's bundled stdlib may not have
            lines += when {
                kind == Kind.NOT_STARTED && check.overLimits ->
                    "This view has $size, more than your layout limits " +
                        "(${count(check.limits.maxServices)} services, ${count(check.limits.maxDependencies)} dependencies), " +
                        "so it is shown as a simple grid."
                kind == Kind.NOT_STARTED ->
                    "This view has $size and is shown as a simple grid, because laying it out may not fit in the IDE's memory."
                kind == Kind.HEAP_RAN_LOW ->
                    "Laying out this view ($size) was stopped because the IDE's memory ran low, so it is shown as a simple grid."
                kind == Kind.OUT_OF_MEMORY ->
                    "Laying out this view ($size) ran out of memory, so it is shown as a simple grid."
                else -> "Laying out this view ($size) failed, so it is shown as a simple grid."
            }
            val needed = "an estimated ${megabytes(check.neededBytes)}"
            val free = megabytes(check.freeHeapBytes)
            val moreMemory = "Raising the limits does not give the IDE more memory: use Help | Change Memory Settings and restart the IDE."
            lines += when {
                kind == Kind.FAILED -> "Your layout limits were kept. The IDE log has the details."
                kind != Kind.NOT_STARTED ->
                    "The layout needs $needed ($free of the IDE's heap was free when it started). Your layout limits were kept. $moreMemory"
                check.memoryFits ->
                    "The layout needs $needed ($free of the IDE's heap is free) and may take up to about ${check.estimatedSeconds} s."
                check.exceedsWholeHeap ->
                    "The layout needs $needed, more than the IDE's whole heap (${megabytes(check.maxHeapBytes)}), so it will very likely run out " +
                        "of memory, which can also disturb other parts of the IDE until it is stopped. $moreMemory"
                else ->
                    "The layout needs $needed, but only $free of the IDE's heap is free, so it may run out of memory and be stopped. $moreMemory"
            }
            lines += "Or show fewer services: hide vendor or single services, minify services in the configuration, or select a service and turn on focus mode."
            return lines.joinToString(" ")
        }

    companion object {
        /**
         * Shown when Help | Change Memory Settings is not available in this IDE run
         */
        fun memorySettingsUnavailableText(maxHeapBytes: Long): String =
            "Change Memory Settings is not available in this IDE run, usually because the IDE was not started " +
                "from its installed launcher (for example from Gradle's runIde task). The IDE's heap is currently " +
                "${megabytes(maxHeapBytes)}. Raise it with the -Xmx option: in the IDE's .vmoptions file, " +
                "in JetBrains Toolbox (the IDE's settings, Configuration, Maximum heap size), or for runIde " +
                "with jvmArgs(\"-Xmx4g\") in build.gradle.kts. Then restart the IDE."
    }
}
