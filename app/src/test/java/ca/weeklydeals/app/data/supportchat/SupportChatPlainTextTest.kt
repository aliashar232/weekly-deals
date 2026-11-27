package ca.weeklydeals.app.data.supportchat

import org.junit.Assert.assertEquals
import org.junit.Test

/** Replies are shown as plain text, so Markdown markers never appear on screen. */
class SupportChatPlainTextTest {
    @Test fun boldMarkersAreRemoved() =
        assertEquals("A short plan for this week", SupportChat.plainText("**A short plan** for this week"))

    @Test fun headingsLoseTheirHashes() = assertEquals("Next steps", SupportChat.plainText("## Next steps"))

    @Test fun listMarkersBecomeBullets() =
        assertEquals("• Call 310-1818\n• Pack a bag", SupportChat.plainText("* Call 310-1818\n- Pack a bag"))

    @Test fun extraBlankLinesCollapse() = assertEquals("One\n\nTwo", SupportChat.plainText("One\n\n\n\nTwo"))

    @Test fun numberedStepsStay() = assertEquals("1. Find a safe place", SupportChat.plainText("1. **Find a safe place**"))
}
