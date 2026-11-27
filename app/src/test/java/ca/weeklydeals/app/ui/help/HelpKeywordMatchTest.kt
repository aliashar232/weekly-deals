package ca.weeklydeals.app.ui.help

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Short keywords match whole words only; longer stems still match inside words. */
class HelpKeywordMatchTest {
    @Test fun catIsNotFoundInsideLocation() = assertFalse(keywordMatches("who sees my location?", "cat"))
    @Test fun catMatchesAsAWord() = assertTrue(keywordMatches("can i bring my cat?", "cat"))
    @Test fun sosMatchesAtTheStart() = assertTrue(keywordMatches("sos help", "sos"))
    @Test fun stemsStillMatchInsideWords() = assertTrue(keywordMatches("where do i put allergies", "allerg"))
    @Test fun accentedLettersCountAsLetters() = assertFalse(keywordMatches("niñosx", "niño"))
}
