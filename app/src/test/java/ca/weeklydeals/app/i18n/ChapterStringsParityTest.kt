package ca.weeklydeals.app.i18n

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterStringsParityTest {
    @Test
    fun `strings xml has complete Spanish parity and matching format specifiers`() {
        val english = readStrings(resourceFile("values"))
        val spanish = readStrings(resourceFile("values-es"))

        assertTrue("Expected translatable strings in values/strings.xml", english.isNotEmpty())
        english.forEach { (name, value) ->
            val translation = spanish[name]
            assertTrue("Missing or blank Spanish translation for $name in values-es/strings.xml", translation?.isNotBlank() == true)
            assertEquals(
                "Format specifiers differ for $name",
                formatSpecifiers(value).sorted(),
                formatSpecifiers(translation!!).sorted(),
            )
        }
        spanish.keys.forEach { name ->
            assertTrue("Extra Spanish string $name missing from values/strings.xml", name in english)
        }
    }

    private fun resourceFile(qualifier: String): File = listOf(
        File("src/main/res/$qualifier/strings.xml"),
        File("app/src/main/res/$qualifier/strings.xml"),
    ).first { it.isFile }

    private fun readStrings(file: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file)
            .getElementsByTagName("string")
        return buildMap {
            for (index in 0 until nodes.length) {
                val node = nodes.item(index)
                val attributes = node.attributes
                val translatable = attributes.getNamedItem("translatable")?.nodeValue
                if (translatable != "false") {
                    put(attributes.getNamedItem("name").nodeValue, node.textContent)
                }
            }
        }
    }

    private fun formatSpecifiers(value: String): List<String> =
        Regex("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[a-zA-Z%]").findAll(value).map { it.value }.toList()
}
