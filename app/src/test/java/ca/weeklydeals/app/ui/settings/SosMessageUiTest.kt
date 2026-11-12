package ca.weeklydeals.app.ui.settings

import android.content.res.Configuration
import ca.weeklydeals.app.data.satellite.CompactSos
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The Satellite SOS message page (47.3): which option is selected and what Save stores. */
// Robolectric only for the last test, which reads the real preset strings.
@RunWith(RobolectricTestRunner::class)
class SosMessageUiTest {

    private val english = listOf(
        "SOS - I need help.",
        "I can't talk. Please call 911 for me.",
        "I'm not safe. Please come to my location.",
        "Please check on me. Don't call my phone.",
    )
    private val spanish = listOf(
        "SOS - Necesito ayuda.",
        "No puedo hablar. Por favor, llama al 911 por mí.",
        "No estoy a salvo. Por favor, ven a donde estoy.",
        "Por favor, comprueba cómo estoy. No me llames.",
    )
    private val custom = english.size

    @Test
    fun `with nothing saved the English default preset is selected`() {
        assertEquals(CompactSos.DEFAULT_MESSAGE, english[0])
        assertEquals(SosMessageSelection(0, ""), sosMessageSelection("", english))
    }

    @Test
    fun `with nothing saved in another language nothing is selected`() {
        assertEquals(SosMessageSelection(null, ""), sosMessageSelection("", spanish))
    }

    @Test
    fun `a saved preset is selected, even when its accents were dropped on saving`() {
        assertEquals(SosMessageSelection(3, ""), sosMessageSelection("Please check on me. Don't call my phone.", english))
        assertEquals(SosMessageSelection(1, ""), sosMessageSelection("No puedo hablar. Por favor, llama al 911 por mi.", spanish))
    }

    @Test
    fun `a saved message that is no preset opens Write my own with its text`() {
        assertEquals(SosMessageSelection(custom, "Back door is open"), sosMessageSelection("Back door is open", english))
    }

    @Test
    fun `saving a preset stores it as it will be sent`() {
        assertEquals("I'm not safe. Please come to my location.", sosMessageToSave(2, english, ""))
        assertEquals("Por favor, comprueba como estoy. No me llames.", sosMessageToSave(3, spanish, ""))
    }

    @Test
    fun `saving my own words tidies them, and refuses what cannot be sent`() {
        assertEquals("Back door is open", sosMessageToSave(custom, english, "  Back door   is open "))
        assertNull(sosMessageToSave(custom, english, ""))
        assertNull(sosMessageToSave(custom, english, "say \"hi\""))
        assertNull(sosMessageToSave(null, english, "Back door is open"))
        assertNull(sosMessageToSave(9, english, ""))
    }

    @Test
    fun `the real presets in every language can be sent, and the English default comes first`() {
        val app = RuntimeEnvironment.getApplication()
        listOf("en", "es").forEach { tag ->
            val context = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
            val presets = SOS_MESSAGE_PRESETS.map(context::getString)
            presets.indices.forEach { assertNotNull("$tag preset $it", sosMessageToSave(it, presets, "")) }
            if (tag == "en") assertEquals(CompactSos.DEFAULT_MESSAGE, presets[0])
        }
    }
}
