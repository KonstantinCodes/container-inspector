package codes.konstantin.containerinspector.parser

import codes.konstantin.containerinspector.model.ServiceGraph
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Parses real compiled containers from the sample Symfony apps (sample-apps/).
 * The fixtures are copies of var/cache/dev/App_KernelDevDebugContainer.xml with the
 * absolute project path replaced by /sample-apps.
 */
class SampleAppContainersTest {

    private fun parseFixture(name: String): ServiceGraph {
        val url = requireNotNull(javaClass.getResource("/containers/$name")) { "Missing fixture $name" }
        return ContainerXmlParser().parse(File(url.toURI()))
    }

    private fun assertNoEmptyIds(graph: ServiceGraph) {
        assertNull(graph.getService(""), "No service may have an empty id")
        assertTrue(graph.getAllServices().none { it.id.isBlank() }, "No service may have a blank id")
    }

    @Test
    fun smallBaselineLoadsWithoutWarnings() {
        val graph = parseFixture("small-baseline.xml")

        assertNoEmptyIds(graph)
        assertEquals(291, graph.getStatistics().totalServices)
        assertTrue(graph.parseWarnings.isEmpty())

        // RedirectController gets two inline "int" services built by router.request_context
        val redirectDependencies = graph.getDirectDependencies("Symfony\\Component\\Routing\\Controller\\RedirectController").map { it.id }
        assertTrue("router.request_context" in redirectDependencies, "Inline factory service should be a dependency: $redirectDependencies")
    }

    @Test
    fun edgeCasesLoadsWithOneWarningForTheMalformedTagAttribute() {
        val graph = parseFixture("edge-cases.xml")

        assertNoEmptyIds(graph)
        assertEquals(292, graph.getStatistics().totalServices)
        assertEquals(
            listOf("1 malformed tag attribute name(s) in edge-cases.xml were renamed so the container could be loaded."),
            graph.parseWarnings
        )

        val brokenTag = graph.getService("app.rule.custom_tag_attributes")!!.tags.single { it.name == "app.rule.broken_xml" }
        assertEquals("value", brokenTag.parameters["attribute_with_spaces"])
    }
}
