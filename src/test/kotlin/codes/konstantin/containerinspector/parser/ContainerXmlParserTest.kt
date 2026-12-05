package codes.konstantin.containerinspector.parser

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertNotNull

class ContainerXmlParserTest {

    @Test
    fun testParseExampleContainer() {
        val parser = ContainerXmlParser()
        val file = File("container_example.xml")

        if (!file.exists()) {
            println("Skipping test - container_example.xml not found")
            return
        }

        val graph = parser.parse(file)
        assertNotNull(graph)

        val stats = graph.getStatistics()
        assertTrue(stats.totalServices > 0, "Should have parsed services")

        println("Parsed ${stats.totalServices} services")
        println("App services: ${stats.appServices}")
        println("Vendor services: ${stats.vendorServices}")
        println("Public services: ${stats.publicServices}")
    }

    private fun parseXml(services: String): codes.konstantin.containerinspector.model.ServiceGraph {
        val file = File.createTempFile("container", ".xml")
        file.deleteOnExit()
        file.writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                "<container xmlns=\"http://symfony.com/schema/dic/services\">\n<services>\n" +
                services.trimIndent() +
                "\n</services>\n</container>\n"
        )
        return ContainerXmlParser().parse(file)
    }

    @Test
    fun inlineServicesAreNotNodesButKeepTheirDependencies() {
        val graph = parseXml(
            """
            <service id="router.request_context" class="Symfony\Component\Routing\RequestContext"/>
            <service id="app.logger" class="App\Logger"/>
            <service id="app.listener" class="App\Listener">
              <argument type="service">
                <service class="int">
                  <factory service="router.request_context" method="getHttpPort"/>
                </service>
              </argument>
              <argument type="service">
                <service class="App\Inline\Helper">
                  <argument type="service" id="app.logger"/>
                </service>
              </argument>
            </service>
            """
        )

        assertNull(graph.getService(""), "Inline definitions must not become a service with an empty id")
        assertEquals(3, graph.getStatistics().totalServices)
        assertEquals(
            setOf("router.request_context", "app.logger"),
            graph.getDirectDependencies("app.listener").map { it.id }.toSet()
        )
        val inlineClasses = graph.getService("app.listener")!!.arguments
            .filterIsInstance<codes.konstantin.containerinspector.model.Argument.InlineServiceArgument>()
            .map { it.className }
        assertEquals(listOf("int", "App\\Inline\\Helper"), inlineClasses)
    }

    @Test
    fun malformedTagAttributeDoesNotPreventLoadingOtherServices() {
        val graph = parseXml(
            """
            <service id="app.first" class="App\First">
              <argument type="service" id="app.second"/>
            </service>
            <service id="app.rule" class="App\Rule">
              <tag name="app.rule" priority="10" attribute with spaces="value" 1st="x"/>
            </service>
            <service id="app.second" class="App\Second"/>
            """
        )

        assertEquals(3, graph.getStatistics().totalServices)
        assertEquals(listOf("app.second"), graph.getDirectDependencies("app.first").map { it.id })
        val tag = graph.getService("app.rule")!!.tags.single()
        assertEquals("app.rule", tag.name)
        assertEquals(mapOf("priority" to "10", "attribute_with_spaces" to "value", "_1st" to "x"), tag.parameters)
        assertEquals(1, graph.parseWarnings.size)
        assertTrue(graph.parseWarnings.single().startsWith("2 malformed"))
    }

    @Test
    fun validFileHasNoWarnings() {
        val graph = parseXml("""<service id="app.a" class="App\A"><tag name="x" key="y"/></service>""")
        assertEquals(1, graph.getStatistics().totalServices)
        assertTrue(graph.parseWarnings.isEmpty())
    }

    @Test(expected = ContainerParseException::class)
    fun brokenXmlThatCannotBeRepairedStillFails() {
        parseXml("""<service id="app.a" class="App\A">""")
    }
}
