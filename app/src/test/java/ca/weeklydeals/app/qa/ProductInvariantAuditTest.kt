package ca.weeklydeals.app.qa

import java.io.File
import java.math.BigDecimal
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/** Fast, file-based regression checks for invariants that must survive UI and database changes. */
class ProductInvariantAuditTest {

    @Test
    fun `cover resources do not leak safety terminology`() {
        val coverFiles = listOf(
            "strings.xml",
            "strings_redesign.xml",
            // These strings are visible on the fake-call notification and system call screen.
            "strings_incoming_call.xml",
        ).map { repoFile("app/src/main/res/values/$it") }

        coverFiles.forEach { file ->
            resourceEntries(file).forEach { entry ->
                forbiddenCoverTerms.forEach { (term, pattern) ->
                    assertFalse(
                        "${file.name}/${entry.name} contains disguised-app term '$term': ${entry.text}",
                        pattern.containsMatchIn(entry.text),
                    )
                }
            }
        }
    }

    @Test
    fun `Room schema exports are complete valid JSON through the declared version`() {
        val currentVersion = declaredDatabaseVersion()
        assertTrue("The audit must include the original version-8 baseline", currentVersion >= 8)

        val schemaDirectory = repoFile("app/schemas/ca.weeklydeals.app.data.local.DealsDatabase")
        assertTrue("Missing Room schema directory: $schemaDirectory", schemaDirectory.isDirectory)

        for (version in 1..currentVersion) {
            val schemaFile = File(schemaDirectory, "$version.json")
            assertTrue("Missing Room schema export: $schemaFile", schemaFile.isFile)

            val root = try {
                JsonParser(schemaFile.readText(Charsets.UTF_8)).parseDocument()
            } catch (exception: IllegalArgumentException) {
                throw AssertionError("Invalid JSON in $schemaFile: ${exception.message}", exception)
            }
            val database = root.asJsonObject(schemaFile)["database"].asJsonObject(schemaFile)
            val exportedVersion = database["version"] as? BigDecimal
                ?: throw AssertionError("Missing numeric database.version in $schemaFile")
            assertEquals("Wrong database.version in $schemaFile", version, exportedVersion.intValueExact())
        }
    }

    @Test
    fun `Spanish resources are well formed and have no duplicate keys`() {
        spanishFiles().forEach { file ->
            val document = parseXml(file)
            val seen = mutableSetOf<String>()
            document.documentElement.childElements().forEach { element ->
                if (!element.hasAttribute("name")) return@forEach
                val key = element.getAttribute("name")
                assertTrue("Blank resource name in $file", key.isNotBlank())
                assertTrue("Duplicate resource key '$key' in $file", seen.add(key))
            }
        }
    }

    @Test
    fun `Spanish resources preserve English printf specifiers`() {
        spanishFiles().forEach { spanishFile ->
            val englishFile = repoFile("app/src/main/res/values/${spanishFile.name}")
            assertTrue("Missing English counterpart for $spanishFile", englishFile.isFile)
            val englishEntries = resourceEntries(englishFile).associateBy { it.key }

            resourceEntries(spanishFile).forEach { spanishEntry ->
                val englishEntry = englishEntries[spanishEntry.key]
                    ?: throw AssertionError("No English counterpart for ${spanishEntry.key} in $englishFile")
                assertEquals(
                    "Printf specifiers differ for ${spanishEntry.key} in ${spanishFile.name}",
                    englishEntry.printfSpecifiers(),
                    spanishEntry.printfSpecifiers(),
                )
            }
        }
    }

    private fun spanishFiles(): List<File> {
        val directory = repoFile("app/src/main/res/values-es")
        val files = directory.listFiles { file -> file.isFile && file.extension == "xml" }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue("No Spanish XML resources found in $directory", files.isNotEmpty())
        return files
    }

    private fun resourceEntries(file: File): List<ResourceEntry> {
        val entries = mutableListOf<ResourceEntry>()
        parseXml(file).documentElement.childElements().forEach { element ->
            val name = element.getAttribute("name")
            when (element.tagName) {
                "string" -> entries += ResourceEntry("string", name, "", element.textContent)
                "plurals" -> element.childElements()
                    .filter { it.tagName == "item" }
                    .forEach { item ->
                        entries += ResourceEntry(
                            "plurals",
                            name,
                            item.getAttribute("quantity"),
                            item.textContent,
                        )
                    }
            }
        }
        return entries
    }

    private fun parseXml(file: File): Document {
        try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "")
                setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "")
                isXIncludeAware = false
                isExpandEntityReferences = false
            }
            return factory.newDocumentBuilder().parse(file)
        } catch (exception: Exception) {
            throw AssertionError("Malformed XML in $file: ${exception.message}", exception)
        }
    }

    private fun declaredDatabaseVersion(): Int {
        val source = repoFile("app/src/main/java/ca/weeklydeals/app/data/local/DealsDatabase.kt")
            .readText(Charsets.UTF_8)
        val match = Regex("@Database\\s*\\([\\s\\S]*?\\bversion\\s*=\\s*(\\d+)").find(source)
            ?: throw AssertionError("Could not find @Database version in DealsDatabase.kt")
        return match.groupValues[1].toInt()
    }

    private fun repoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("Missing repository file: $relativePath")
    }

    private fun Element.childElements(): List<Element> {
        val elements = mutableListOf<Element>()
        for (index in 0 until childNodes.length) {
            val child = childNodes.item(index)
            if (child.nodeType == Node.ELEMENT_NODE) elements += child as Element
        }
        return elements
    }

    private data class ResourceEntry(
        val type: String,
        val name: String,
        val variant: String,
        val text: String,
    ) {
        val key: String = "$type/$name/$variant"

        fun printfSpecifiers(): List<String> = printfPattern.findAll(text)
            .map { it.value }
            .sorted()
            .toList()
    }

    private fun Any?.asJsonObject(source: File): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return this as? Map<String, Any?>
            ?: throw AssertionError("Expected a JSON object in $source")
    }

    /** Strict JSON parser used instead of Android's org.json, which is unavailable on a plain JVM. */
    private class JsonParser(private val source: String) {
        private var offset = 0

        fun parseDocument(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (offset != source.length) fail("Unexpected trailing content")
            return value
        }

        private fun parseValue(): Any? {
            if (offset >= source.length) fail("Expected a value")
            return when (source[offset]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val result = linkedMapOf<String, Any?>()
            if (consume('}')) return result
            while (true) {
                if (offset >= source.length || source[offset] != '"') fail("Expected an object key")
                val key = parseString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                if (result.put(key, parseValue()) != null) fail("Duplicate object key '$key'")
                skipWhitespace()
                if (consume('}')) return result
                expect(',')
                skipWhitespace()
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val result = mutableListOf<Any?>()
            if (consume(']')) return result
            while (true) {
                result += parseValue()
                skipWhitespace()
                if (consume(']')) return result
                expect(',')
                skipWhitespace()
            }
        }

        private fun parseString(): String {
            expect('"')
            val result = StringBuilder()
            while (offset < source.length) {
                when (val character = source[offset++]) {
                    '"' -> return result.toString()
                    '\\' -> {
                        if (offset >= source.length) fail("Unterminated escape sequence")
                        when (val escaped = source[offset++]) {
                            '"', '\\', '/' -> result.append(escaped)
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                if (offset + 4 > source.length) fail("Incomplete Unicode escape")
                                val digits = source.substring(offset, offset + 4)
                                if (digits.any { !it.isDigit() && it.lowercaseChar() !in 'a'..'f' }) {
                                    fail("Invalid Unicode escape")
                                }
                                result.append(digits.toInt(16).toChar())
                                offset += 4
                            }
                            else -> fail("Invalid escape sequence '\\$escaped'")
                        }
                    }
                    else -> {
                        if (character <= '\u001F') fail("Unescaped control character in string")
                        result.append(character)
                    }
                }
            }
            fail("Unterminated string")
        }

        private fun parseNumber(): BigDecimal {
            val match = numberPattern.find(source, offset)
            if (match == null || match.range.first != offset) fail("Expected a value")
            offset = match.range.last + 1
            return BigDecimal(match.value)
        }

        private fun <T> parseLiteral(literal: String, value: T): T {
            if (!source.startsWith(literal, offset)) fail("Expected '$literal'")
            offset += literal.length
            return value
        }

        private fun skipWhitespace() {
            while (offset < source.length && source[offset] in " \t\r\n") offset++
        }

        private fun expect(character: Char) {
            if (!consume(character)) fail("Expected '$character'")
        }

        private fun consume(character: Char): Boolean {
            if (offset >= source.length || source[offset] != character) return false
            offset++
            return true
        }

        private fun fail(message: String): Nothing {
            throw IllegalArgumentException("$message at character $offset")
        }

        private companion object {
            val numberPattern = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")
        }
    }

    private companion object {
        val printfPattern = Regex(
            "%(?:\\d+\\$)?[-#+ 0,(<]*(?:\\d+)?(?:\\.\\d+)?(?:[tT])?[a-zA-Z%]",
        )
        val forbiddenCoverTerms = listOf(
            "domestic",
            "abuse",
            "survivor",
            "hidden vault",
            "secret pin",
            "emergency sos",
        ).map { term ->
            val words = term.split(" ").joinToString("\\s+") { Regex.escape(it) }
            term to Regex("\\b$words\\b", RegexOption.IGNORE_CASE)
        }
    }
}
