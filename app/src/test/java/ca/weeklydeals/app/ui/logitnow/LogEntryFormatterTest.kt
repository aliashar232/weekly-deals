package ca.weeklydeals.app.ui.logitnow

import ca.weeklydeals.app.data.local.entity.NoteType
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LogEntryFormatterTest {
    private val zone = ZoneId.of("America/Edmonton")

    @Test
    fun `plain line is saved as a note with only the typed words`() {
        val entry = LogEntryFormatter.format(LogItNowDraft(text = "  Shouting at the door  "), testLabels, zone)

        assertEquals(LogEntry(NoteType.NOTE, "", "Shouting at the door"), entry)
    }

    @Test
    fun `either chip makes a security event titled with the chip`() {
        val followed = LogEntryFormatter.format(LogItNowDraft(text = "x", chips = setOf(LogChip.FOLLOWED)), testLabels, zone)
        val both = LogEntryFormatter.format(LogItNowDraft(text = "x", chips = LogChip.entries.toSet()), testLabels, zone)

        assertEquals(NoteType.SECURITY_EVENT, followed.type)
        assertEquals("Followed", followed.title)
        assertEquals("Followed · Breach", both.title)
    }

    @Test
    fun `prompt answers become labelled lines and blank ones are left out`() {
        val draft = LogItNowDraft(
            text = "Saw the car again",
            chips = setOf(LogChip.FOLLOWED),
            answers = mapOf(
                LogPrompt.FOLLOWED_THIS_TIME to " Parked outside work ",
                LogPrompt.FOLLOWED_BEFORE to "   ",
                LogPrompt.FOLLOWED_WITNESS to "A coworker",
            ),
        )

        val body = LogEntryFormatter.format(draft, testLabels, zone).body

        assertEquals("Saw the car again\n\nThis time? Parked outside work\nWitness? A coworker", body)
    }

    @Test
    fun `answers for a chip that was turned off are not saved`() {
        val draft = LogItNowDraft(
            text = "Message at night",
            chips = setOf(LogChip.FOLLOWED),
            answers = mapOf(LogPrompt.BREACH_REFERENCE to "REF-0001"),
        )

        assertFalse(LogEntryFormatter.format(draft, testLabels, zone).body.contains("REF-0001"))
    }

    @Test
    fun `earlier time is written in local time and marked as a guess`() {
        val earlier = LocalDateTime.of(2026, 11, 20, 21, 0).atZone(zone).toInstant().toEpochMilli()
        val draft = LogItNowDraft(text = "Phone calls", whenChoice = WhenChoice.EARLIER, earlierAt = earlier, isGuess = true)

        val body = LogEntryFormatter.format(draft, testLabels, zone).body

        assertEquals("Phone calls\n\nWhen: Earlier, 2026-11-20 21:00 (guess)", body)
    }

    @Test
    fun `now, not sure, where and who are labelled lines`() {
        val now = LogEntryFormatter.format(
            LogItNowDraft(text = "a", whenChoice = WhenChoice.NOW, where = " Bus stop ", who = "Nobody"),
            testLabels,
            zone,
        )
        val unsure = LogEntryFormatter.format(LogItNowDraft(text = "a", whenChoice = WhenChoice.NOT_SURE), testLabels, zone)

        assertEquals("a\n\nWhen: Now\nWhere: Bus stop\nWho was there: Nobody", now.body)
        assertEquals("a\n\nWhen: Not sure", unsure.body)
    }
}

internal val testLabels = LogLabels(
    prompts = mapOf(
        LogPrompt.FOLLOWED_THIS_TIME to "This time?",
        LogPrompt.FOLLOWED_BEFORE to "Before?",
        LogPrompt.FOLLOWED_PLACE to "Place?",
        LogPrompt.FOLLOWED_RECOGNISED to "Recognised?",
        LogPrompt.FOLLOWED_WITNESS to "Witness?",
        LogPrompt.BREACH_CONDITION to "Condition?",
        LogPrompt.BREACH_SAW to "Saw?",
        LogPrompt.BREACH_WITNESS to "Breach witness?",
        LogPrompt.BREACH_REPORTED to "Reported?",
        LogPrompt.BREACH_REFERENCE to "Reference?",
    ),
    chipTitles = mapOf(LogChip.FOLLOWED to "Followed", LogChip.ORDER_BREACH to "Breach"),
    whenLabel = "When",
    now = "Now",
    earlier = "Earlier",
    notSure = "Not sure",
    guess = "guess",
    where = "Where",
    who = "Who was there",
)
