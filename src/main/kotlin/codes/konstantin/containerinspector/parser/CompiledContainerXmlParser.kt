package codes.konstantin.containerinspector.parser

import codes.konstantin.containerinspector.model.*
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.SAXParseException
import java.io.File
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Parser for compiled Symfony container XML files (var/cache/dev/App_KernelDevDebugContainer.xml)
 *
 * Format:
 * - Uses <service> elements
 * - Tags are direct children: <tag name="..." attribute="value"/>
 * - Calls are direct children: <call method="..."><argument>...</argument></call>
 */
class CompiledContainerXmlParser {

    /**
     * Parse a compiled container XML file and return a ServiceGraph
     */
    fun parse(file: File): ServiceGraph {
        val graph = ServiceGraph()

        try {
            // Clean the XML content to remove trailing content
            val cleanedContent = cleanXmlContent(file.readText())
            val parsed = parseDocument(cleanedContent)
            val document = parsed.first
            val repairedAttributes = parsed.second
            document.documentElement.normalize()
            if (repairedAttributes > 0) {
                graph.parseWarnings = listOf(
                    "$repairedAttributes malformed tag attribute name(s) in ${file.name} were renamed so the container could be loaded."
                )
            }

            // Only top-level <service> elements (children of <services>) are services. Anonymous inline
            // definitions nested inside arguments have no id and are handled by parseArgument().
            // In compiled container, aliases are stored as attributes on service elements
            // Format: <service id="alias_name" alias="real_service_id"/>
            val aliasMap = mutableMapOf<String, MutableList<String>>()
            val serviceElements = topLevelServiceElements(document)

            // First pass: collect all aliases
            for (element in serviceElements) {
                val serviceId = element.getAttribute("id")
                val aliasAttribute = element.getAttribute("alias")

                // If this service element has an alias attribute, it's an alias definition
                if (aliasAttribute.isNotEmpty() && !serviceId.startsWith(".")) {
                    // This service ID is an alias for the service specified in the alias attribute
                    aliasMap.getOrPut(aliasAttribute) { mutableListOf() }.add(serviceId)
                }
            }

            // Register all aliases in the graph first
            graph.resolveAliases(aliasMap)

            // Second pass: parse actual service definitions
            for (element in serviceElements) {
                // Skip alias definitions
                if (element.getAttribute("alias").isNotEmpty()) {
                    continue
                }

                // Check if service has container.excluded tag
                if (hasContainerExcludedTag(element)) {
                    continue
                }

                // Regular service definition
                val service = parseServiceDefinition(element, aliasMap)
                graph.addService(service)
            }

            // After all services are added, resolve tagged iterator dependencies
            graph.resolveTaggedIterators()
        } catch (e: Exception) {
            throw ContainerParseException("Failed to parse compiled container XML: ${e.message}", e)
        }

        return graph
    }

    /**
     * Parse the XML strictly. Only if that fails, repair malformed tag attribute names and parse again,
     * so a valid file is parsed exactly once. Returns the document and the number of repaired attributes.
     */
    private fun parseDocument(content: String): Pair<Document, Int> {
        try {
            return newDocumentBuilder().parse(content.byteInputStream()) to 0
        } catch (strictError: SAXParseException) {
            val repair = repairTagAttributeNames(content)
            if (repair.second == 0) {
                throw strictError
            }
            return newDocumentBuilder().parse(repair.first.byteInputStream()) to repair.second
        }
    }

    private fun newDocumentBuilder(): DocumentBuilder {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isValidating = false
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        return factory.newDocumentBuilder().apply {
            // Silence the default "[Fatal Error]" output on stderr; errors are still thrown
            setErrorHandler(null)
        }
    }

    /**
     * Symfony writes tag attribute names verbatim, so a tag attribute such as `attribute with spaces`
     * produces invalid XML (`<tag name="x" attribute with spaces="value"/>`). Rename such attributes
     * to valid XML names. Values are escaped by Symfony, so they never contain a raw quote.
     */
    internal fun repairTagAttributeNames(content: String): Pair<String, Int> {
        var repairedCount = 0
        val repaired = TAG_ELEMENT.replace(content) { match ->
            val element = match.value
            val builder = StringBuilder("<tag")
            val usedNames = mutableSetOf<String>()
            var position = "<tag".length
            while (true) {
                val equals = element.indexOf("=\"", position)
                val valueEnd = if (equals < 0) -1 else element.indexOf('"', equals + 2)
                if (equals < 0 || valueEnd < 0) {
                    builder.append(element, position, element.length)
                    break
                }
                val name = element.substring(position, equals).trim()
                var safeName = toXmlName(name)
                if (safeName != name) {
                    repairedCount++
                }
                while (!usedNames.add(safeName)) {
                    safeName += "_"
                }
                builder.append(' ').append(safeName).append(element, equals, valueEnd + 1)
                position = valueEnd + 1
            }
            builder.toString()
        }
        return repaired to repairedCount
    }

    private fun toXmlName(name: String): String {
        if (XML_NAME.matches(name)) {
            return name
        }
        val replaced = name.map { if (XML_NAME_CHAR.matches(it.toString())) it else '_' }.joinToString("")
        return if (replaced.isEmpty() || !XML_NAME_START_CHAR.matches(replaced.substring(0, 1))) "_$replaced" else replaced
    }

    /**
     * The <service> elements directly below <container><services>
     */
    private fun topLevelServiceElements(document: Document): List<Element> {
        val result = mutableListOf<Element>()
        for (servicesNode in childElements(document.documentElement, "services")) {
            result.addAll(childElements(servicesNode, "service"))
        }
        return result
    }

    private fun childElements(parent: Element, tagName: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && (node as Element).tagName == tagName) {
                result.add(node)
            }
        }
        return result
    }

    /**
     * Services referenced anywhere inside an inline definition (its arguments, calls, factory, ...)
     */
    private fun collectServiceReferences(element: Element): List<String> {
        val references = linkedSetOf<String>()
        val arguments = element.getElementsByTagName("argument")
        for (i in 0 until arguments.length) {
            val argument = arguments.item(i) as Element
            val id = argument.getAttribute("id")
            if (argument.getAttribute("type") == "service" && id.isNotEmpty()) {
                references.add(id)
            }
        }
        val factories = element.getElementsByTagName("factory")
        for (i in 0 until factories.length) {
            val service = (factories.item(i) as Element).getAttribute("service")
            if (service.isNotEmpty()) {
                references.add(service)
            }
        }
        return references.toList()
    }

    /**
     * Parse a single service definition element
     */
    private fun parseServiceDefinition(
        element: Element,
        aliasMap: Map<String, List<String>>
    ): ServiceDefinition {
        val id = element.getAttribute("id")
        val className = element.getAttribute("class").ifEmpty { null }
        val isPublic = element.getAttribute("public").toBoolean()
        val isSynthetic = element.getAttribute("synthetic").toBoolean()
        val isLazy = element.getAttribute("lazy").toBoolean()
        val isShared = element.getAttribute("shared").toBoolean()
        val isAbstract = element.getAttribute("abstract").toBoolean()
        val isAutowired = element.getAttribute("autowire").toBoolean()
        val isAutoconfigured = element.getAttribute("autoconfigure").toBoolean()
        val isDeprecated = element.getAttribute("deprecated").toBoolean()
        val file = element.getAttribute("file")

        val arguments = parseArguments(element)
        val tags = parseTags(element)
        val calls = parseMethodCalls(element)
        val aliases = aliasMap[id] ?: emptyList()

        return ServiceDefinition(
            id = id,
            className = className,
            isPublic = isPublic,
            isSynthetic = isSynthetic,
            isLazy = isLazy,
            isShared = isShared,
            isAbstract = isAbstract,
            isAutowired = isAutowired,
            isAutoconfigured = isAutoconfigured,
            isDeprecated = isDeprecated,
            file = file,
            arguments = arguments,
            tags = tags,
            calls = calls,
            aliases = aliases
        )
    }

    /**
     * Parse constructor arguments (direct children)
     */
    private fun parseArguments(element: Element): List<Argument> {
        val arguments = mutableListOf<Argument>()
        val childNodes = element.childNodes

        for (i in 0 until childNodes.length) {
            val node = childNodes.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val argElement = node as Element
                if (argElement.tagName == "argument") {
                    arguments.add(parseArgument(argElement))
                }
            }
        }

        return arguments
    }

    /**
     * Parse a single argument element
     */
    private fun parseArgument(element: Element): Argument {
        val type = element.getAttribute("type")
        val id = element.getAttribute("id")
        val tag = element.getAttribute("tag")

        return when {
            type == "tagged_iterator" && tag.isNotEmpty() -> Argument.TaggedIteratorArgument(tag)
            type == "service" && id.isNotEmpty() -> Argument.ServiceArgument(id)
            type == "service" -> childElements(element, "service").firstOrNull()?.let { inline ->
                Argument.InlineServiceArgument(inline.getAttribute("class").ifEmpty { null }, collectServiceReferences(inline))
            } ?: Argument.NullArgument()
            element.textContent.isNotEmpty() -> Argument.StringArgument(element.textContent)
            else -> Argument.NullArgument()
        }
    }

    /**
     * Parse service tags (direct children)
     * Format: <tag name="..." attribute="value"/>
     */
    private fun parseTags(element: Element): List<Tag> {
        val tags = mutableListOf<Tag>()
        val childNodes = element.childNodes

        for (i in 0 until childNodes.length) {
            val node = childNodes.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val childElement = node as Element
                if (childElement.tagName == "tag") {
                    val tagName = childElement.getAttribute("name")
                    val parameters = mutableMapOf<String, String>()

                    // All attributes except "name" are parameters
                    val attributes = childElement.attributes
                    for (j in 0 until attributes.length) {
                        val attr = attributes.item(j)
                        if (attr.nodeName != "name") {
                            parameters[attr.nodeName] = attr.nodeValue
                        }
                    }

                    tags.add(Tag(tagName, parameters))
                }
            }
        }

        return tags
    }

    /**
     * Parse method calls (direct children)
     * Format: <call method="..."><argument>...</argument></call>
     */
    private fun parseMethodCalls(element: Element): List<MethodCall> {
        val calls = mutableListOf<MethodCall>()
        val childNodes = element.childNodes

        for (i in 0 until childNodes.length) {
            val node = childNodes.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val childElement = node as Element
                if (childElement.tagName == "call") {
                    val method = childElement.getAttribute("method")
                    val arguments = mutableListOf<Argument>()

                    // Parse call arguments
                    val argNodes = childElement.getElementsByTagName("argument")
                    for (j in 0 until argNodes.length) {
                        val argElement = argNodes.item(j) as Element
                        arguments.add(parseArgument(argElement))
                    }

                    calls.add(MethodCall(method, arguments))
                }
            }
        }

        return calls
    }

    /**
     * Check if a service has the container.excluded tag
     */
    private fun hasContainerExcludedTag(element: Element): Boolean {
        val childNodes = element.childNodes
        for (i in 0 until childNodes.length) {
            val node = childNodes.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val childElement = node as Element
                if (childElement.tagName == "tag" && childElement.getAttribute("name") == "container.excluded") {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Clean XML content by removing anything after the closing root tag
     */
    private fun cleanXmlContent(content: String): String {
        val rootClosingPattern = Regex("""</\w+>\s*$""", RegexOption.MULTILINE)
        val match = rootClosingPattern.findAll(content).lastOrNull()

        return if (match != null) {
            content.substring(0, match.range.last + 1)
        } else {
            content
        }
    }

    /**
     * Convert string to boolean, treating empty string as false
     */
    private fun String.toBoolean(): Boolean {
        return this == "true" || this == "1"
    }

    private companion object {
        val TAG_ELEMENT = Regex("""<tag\s[^>]*>""")
        const val NAME_START_CHARS = """A-Za-z_:À-￿"""
        const val NAME_CHARS = """${NAME_START_CHARS}0-9.\-·"""
        val XML_NAME_START_CHAR = Regex("[$NAME_START_CHARS]")
        val XML_NAME_CHAR = Regex("[$NAME_CHARS]")
        val XML_NAME = Regex("[$NAME_START_CHARS][$NAME_CHARS]*")
    }
}
