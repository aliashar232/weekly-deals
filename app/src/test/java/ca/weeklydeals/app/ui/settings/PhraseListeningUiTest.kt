package ca.weeklydeals.app.ui.settings

import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.sound.ListeningStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The "Listen for my phrase" switch (39.3) on the Voice trigger phrase page. */
class PhraseListeningUiTest {

    @Test
    fun `off and disabled without a saved phrase`() {
        val ui = phraseListeningUi(savedPhrase = "", micGranted = true, listening = ListeningStatus.Off)

        assertFalse(ui.checked)
        assertFalse(ui.enabled)
        assertTrue(ui.needsSetup)
        assertEquals(R.string.settings_trigger_listen_off, ui.status)
    }

    @Test
    fun `disabled without the microphone permission`() {
        val ui = phraseListeningUi("purple umbrella", micGranted = false, listening = ListeningStatus.Off)

        assertFalse(ui.enabled)
        assertTrue(ui.needsSetup)
    }

    @Test
    fun `an invalid saved phrase does not enable it`() {
        assertFalse(phraseListeningUi("a", micGranted = true, listening = ListeningStatus.Off).enabled)
    }

    @Test
    fun `enabled with a saved phrase and the permission`() {
        val ui = phraseListeningUi("purple umbrella", micGranted = true, listening = ListeningStatus.Off)

        assertTrue(ui.enabled)
        assertFalse(ui.checked)
        assertFalse(ui.needsSetup)
    }

    @Test
    fun `on while listening, and can always be turned off`() {
        val ui = phraseListeningUi("", micGranted = false, listening = ListeningStatus.Listening)

        assertTrue(ui.checked)
        assertTrue(ui.enabled)
        assertFalse(ui.needsSetup)
        assertEquals(R.string.settings_trigger_listen_on, ui.status)
        assertFalse(ui.statusIsError)
    }

    @Test
    fun `a failure shows as an error and can be retried`() {
        val ui = phraseListeningUi("purple umbrella", micGranted = true, listening = ListeningStatus.Unavailable)

        assertFalse(ui.checked)
        assertTrue(ui.enabled)
        assertTrue(ui.statusIsError)
        assertEquals(R.string.settings_trigger_listen_unavailable, ui.status)
    }
}
