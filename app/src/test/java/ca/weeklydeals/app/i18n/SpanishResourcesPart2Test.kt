package ca.weeklydeals.app.i18n

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class SpanishResourcesPart2Test {

    @Test
    fun `part two Spanish resources are complete and preserve format specifiers`() {
        for (fileName in resourceFiles) {
            val english = readResources(resourceFile("values", fileName))
            val spanish = readResources(resourceFile("values-es", fileName))

            for ((key, englishParts) in english) {
                val spanishParts = spanish[key]
                assertNotNull("$fileName/$key is missing from values-es", spanishParts)
                val translatedParts = spanishParts!!
                for ((part, englishText) in englishParts) {
                    val location = "$fileName/$key${if (part.isEmpty()) "" else " ($part)"}"
                    val spanishText = translatedParts[part]
                    assertNotNull("$location is missing from values-es", spanishText)
                    val translatedText = spanishText!!
                    assertTrue("$location is blank", translatedText.isNotBlank())
                    assertEquals(
                        "$location has different format specifiers",
                        formatSpecifiers(englishText).sorted(),
                        formatSpecifiers(translatedText).sorted(),
                    )
                }
            }
        }
    }

    private fun readResources(file: File): Map<String, Map<String, String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val resources = mutableMapOf<String, Map<String, String>>()
        for (index in 0 until root.childNodes.length) {
            val element = root.childNodes.item(index) as? Element ?: continue
            if (!element.hasAttribute("name") || element.getAttribute("translatable") == "false") continue

            val key = "${element.tagName}:${element.getAttribute("name")}"
            resources[key] = if (element.tagName == "plurals") {
                val items = mutableMapOf<String, String>()
                for (itemIndex in 0 until element.childNodes.length) {
                    val item = element.childNodes.item(itemIndex) as? Element ?: continue
                    if (item.tagName == "item") items[item.getAttribute("quantity")] = item.textContent
                }
                items
            } else {
                mapOf("" to element.textContent)
            }
        }
        return resources
    }

    private fun formatSpecifiers(text: String): List<String> =
        Regex("%(?:\\d+\\$)?[a-zA-Z]").findAll(text).map { it.value }.toList()

    private fun resourceFile(qualifier: String, fileName: String): File {
        val relativePath = "src/main/res/$qualifier/$fileName"
        return listOf(File(relativePath), File("app/$relativePath"))
            .firstOrNull { it.isFile } ?: error("Resource file not found: $relativePath")
    }

    private companion object {
        val resourceFiles = listOf(
            "strings_admin_sprint2.xml",
            "strings_chat_sprint2.xml",
            "strings_check_in.xml",
            "strings_emergency_voice.xml",
            "strings_entries_resources.xml",
            "strings_evidence_export.xml",
            "strings_help.xml",
            "strings_location_sharing.xml",
            "strings_nearby_services.xml",
            "strings_onboarding.xml",
            "strings_preparation.xml",
            "strings_resources_sprint2.xml",
            "strings_safety_plan.xml",
            "strings_sprint2_integration.xml",
            "strings_trusted_wallet_sprint2.xml",
        )
    }
}
