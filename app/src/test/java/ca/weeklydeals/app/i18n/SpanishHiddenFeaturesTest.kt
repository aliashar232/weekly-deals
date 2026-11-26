package ca.weeklydeals.app.i18n

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpanishHiddenFeaturesTest {
    @Test
    fun `every translatable hidden feature string has Spanish text and matching format specifiers`() {
        val english = readStrings(resourceFile("values"))
        val spanish = readStrings(resourceFile("values-es"))

        assertTrue("Expected translatable English strings", english.isNotEmpty())
        english.forEach { (name, value) ->
            val translation = spanish[name]
            assertTrue("Missing or blank Spanish translation for $name", translation?.isNotBlank() == true)
            assertEquals(
                "Format specifiers differ for $name",
                formatSpecifiers(value),
                formatSpecifiers(translation!!),
            )
        }
    }

    private fun resourceFile(qualifier: String): File = listOf(
        File("src/main/res/$qualifier/strings_hidden_features.xml"),
        File("app/src/main/res/$qualifier/strings_hidden_features.xml"),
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
        FORMAT_SPECIFIER.findAll(value).map { it.value }.toList()

    private companion object {
        val FORMAT_SPECIFIER = Regex("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[a-zA-Z%]")
    }
}
