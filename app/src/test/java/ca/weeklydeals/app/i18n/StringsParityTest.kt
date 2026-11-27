package ca.weeklydeals.app.i18n

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Every translatable English string has a Spanish twin, and Spanish has no strings English lacks.
 * Reads the resource XML directly, so it covers strings added in any file under values/ and values-es/.
 */
class StringsParityTest {
    private fun names(folder: String): Set<String> {
        val dir = listOf(File("src/main/res/$folder"), File("app/src/main/res/$folder")).first { it.isDirectory }
        val factory = DocumentBuilderFactory.newInstance()
        return dir.listFiles { f -> f.name.endsWith(".xml") }.orEmpty().flatMap { file ->
            val doc = factory.newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            (0 until nodes.length).map { nodes.item(it) as Element }
                .filter { it.getAttribute("translatable") != "false" }
                .map { it.getAttribute("name") }
        }.toSet()
    }

    @Test fun everyEnglishStringHasSpanish() {
        val missing = names("values") - names("values-es")
        assertTrue("Missing Spanish for: ${missing.sorted().take(40)}", missing.isEmpty())
    }

    @Test fun spanishHasNoOrphans() {
        val orphans = names("values-es") - names("values")
        assertTrue("Spanish-only strings: ${orphans.sorted().take(40)}", orphans.isEmpty())
    }
}
