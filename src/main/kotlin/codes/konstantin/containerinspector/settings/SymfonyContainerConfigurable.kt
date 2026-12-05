package codes.konstantin.containerinspector.settings

import codes.konstantin.containerinspector.layout.LayoutMemoryGuard
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.ui.dsl.builder.*
import javax.swing.JComponent

private val LIMIT_RANGE = 100..10_000_000

class SymfonyContainerConfigurable(private val project: Project) : Configurable {

    private var depthValue = 2
    private var hideVendorValue = false
    private var namespaceFilterValue = ""
    private var caseSensitiveValue = false
    private var maxServicesValue = LayoutMemoryGuard.DEFAULT_MAX_SERVICES
    private var maxDependenciesValue = LayoutMemoryGuard.DEFAULT_MAX_DEPENDENCIES

    override fun getDisplayName(): String {
        return "Container Inspector for Symfony"
    }

    override fun createComponent(): JComponent {
        val settings = SymfonyContainerSettings.getInstance(project)

        // Initialize values from settings
        depthValue = settings.defaultExpansionDepth
        hideVendorValue = settings.hideVendorServicesByDefault
        namespaceFilterValue = settings.namespaceFilter
        caseSensitiveValue = settings.caseSensitiveSearch
        maxServicesValue = settings.layoutMaxServices
        maxDependenciesValue = settings.layoutMaxDependencies

        return panel {
            group("General Settings") {
                row("Default expansion depth:") {
                    intTextField(1..10)
                        .bindIntText(::depthValue)
                        .comment("Number of levels to expand in the dependency graph by default")
                }

                row {
                    checkBox("Hide vendor/framework services by default")
                        .bindSelected(::hideVendorValue)
                        .comment("Filter out non-application services when loading the container")
                }

                row {
                    checkBox("Case sensitive search")
                        .bindSelected(::caseSensitiveValue)
                        .comment("Enable case-sensitive matching for service searches")
                }
            }

            group("Graph Layout") {
                row("Maximum services:") {
                    intTextField(LIMIT_RANGE, keyboardStep = LayoutMemoryGuard.SERVICES_STEP)
                        .bindIntText(::maxServicesValue)
                }
                row("Maximum dependencies:") {
                    intTextField(LIMIT_RANGE, keyboardStep = LayoutMemoryGuard.DEPENDENCIES_STEP)
                        .bindIntText(::maxDependenciesValue)
                        .comment(
                            "Larger views are shown as a simple grid, with an option to lay them out anyway. " +
                                "Defaults: ${LayoutMemoryGuard.count(LayoutMemoryGuard.DEFAULT_MAX_SERVICES)} services, " +
                                "${LayoutMemoryGuard.count(LayoutMemoryGuard.DEFAULT_MAX_DEPENDENCIES)} dependencies. " +
                                "Large layouts need a lot of the IDE's memory (about 1 GB for 6,000 services); " +
                                "a layout that runs low on memory is stopped and shown as a grid."
                        )
                }
            }

            group("Filters") {
                row("Namespace filter:") {
                    textField()
                        .bindText(::namespaceFilterValue)
                        .comment("Filter services by namespace (e.g., App\\)")
                        .columns(COLUMNS_LARGE)
                }
            }
        }
    }

    override fun isModified(): Boolean {
        val settings = SymfonyContainerSettings.getInstance(project)
        return depthValue != settings.defaultExpansionDepth ||
                hideVendorValue != settings.hideVendorServicesByDefault ||
                namespaceFilterValue != settings.namespaceFilter ||
                caseSensitiveValue != settings.caseSensitiveSearch ||
                maxServicesValue != settings.layoutMaxServices ||
                maxDependenciesValue != settings.layoutMaxDependencies
    }

    override fun apply() {
        val settings = SymfonyContainerSettings.getInstance(project)
        settings.defaultExpansionDepth = depthValue
        settings.hideVendorServicesByDefault = hideVendorValue
        settings.namespaceFilter = namespaceFilterValue
        settings.caseSensitiveSearch = caseSensitiveValue
        settings.layoutMaxServices = maxServicesValue
        settings.layoutMaxDependencies = maxDependenciesValue
    }

    override fun reset() {
        val settings = SymfonyContainerSettings.getInstance(project)
        depthValue = settings.defaultExpansionDepth
        hideVendorValue = settings.hideVendorServicesByDefault
        namespaceFilterValue = settings.namespaceFilter
        caseSensitiveValue = settings.caseSensitiveSearch
        maxServicesValue = settings.layoutMaxServices
        maxDependenciesValue = settings.layoutMaxDependencies
    }
}
