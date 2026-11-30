package ca.weeklydeals.app.ui.logitnow

import ca.weeklydeals.app.data.local.entity.NoteType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The two optional chips on "Log it now" (#125). Either one makes the entry a Security Event (design doc 2.7.6). */
enum class LogChip { FOLLOWED, ORDER_BREACH }

/** Extra prompts a chip adds. Answers are optional and only saved when typed. */
enum class LogPrompt(val chip: LogChip) {
    FOLLOWED_THIS_TIME(LogChip.FOLLOWED),
    FOLLOWED_BEFORE(LogChip.FOLLOWED),
    FOLLOWED_PLACE(LogChip.FOLLOWED),
    FOLLOWED_RECOGNISED(LogChip.FOLLOWED),
    FOLLOWED_WITNESS(LogChip.FOLLOWED),
    BREACH_CONDITION(LogChip.ORDER_BREACH),
    BREACH_SAW(LogChip.ORDER_BREACH),
    BREACH_WITNESS(LogChip.ORDER_BREACH),
    BREACH_REPORTED(LogChip.ORDER_BREACH),
    BREACH_REFERENCE(LogChip.ORDER_BREACH),
}

/** When the event happened, kept separate from when it was written down. */
enum class WhenChoice { NOW, EARLIER, NOT_SURE }

/** What the survivor has typed so far. Lives only in ViewModel memory until it is saved. */
data class LogItNowDraft(
    val text: String = "",
    val chips: Set<LogChip> = emptySet(),
    val answers: Map<LogPrompt, String> = emptyMap(),
    val whenChoice: WhenChoice? = null,
    /** Local date-time chosen for [WhenChoice.EARLIER], as epoch millis. */
    val earlierAt: Long? = null,
    val isGuess: Boolean = false,
    val where: String = "",
    val who: String = "",
)

/** Labels written into the note body, resolved from string resources by the screen. */
data class LogLabels(
    val prompts: Map<LogPrompt, String>,
    val chipTitles: Map<LogChip, String>,
    val whenLabel: String,
    val now: String,
    val earlier: String,
    val notSure: String,
    val guess: String,
    val where: String,
    val who: String,
    /** Label for the line naming a voice note saved in Documents, e.g. "Voice note (in Documents)". */
    val voice: String = "",
)

/** The note that will be written: type, title and body (the hash chain covers all three). */
data class LogEntry(val type: NoteType, val title: String, val body: String)

/**
 * Turns a draft into one journal note without any schema change (#125): the optional answers are
 * written as labelled lines under the survivor's own words, so the existing hash chain covers them.
 * Blank answers are left out. Location is never added.
 */
object LogEntryFormatter {
    private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    /** [voiceFile] names a voice note already saved in Documents; it is listed so the chain covers the link. */
    fun format(draft: LogItNowDraft, labels: LogLabels, zone: ZoneId, voiceFile: String? = null): LogEntry {
        val type = if (draft.chips.isEmpty()) NoteType.NOTE else NoteType.SECURITY_EVENT
        val title = LogChip.entries.filter { it in draft.chips }
            .mapNotNull { labels.chipTitles[it] }
            .joinToString(" · ")
        val lines = mutableListOf<String>()
        LogPrompt.entries
            .filter { it.chip in draft.chips }
            .forEach { prompt ->
                val answer = draft.answers[prompt]?.trim().orEmpty()
                val label = labels.prompts[prompt]
                if (answer.isNotEmpty() && label != null) lines += "$label $answer"
            }
        whenLine(draft, labels, zone)?.let { lines += "${labels.whenLabel}: $it" }
        draft.where.trim().takeIf { it.isNotEmpty() }?.let { lines += "${labels.where}: $it" }
        draft.who.trim().takeIf { it.isNotEmpty() }?.let { lines += "${labels.who}: $it" }
        voiceFile?.let { lines += "${labels.voice}: $it" }

        val text = draft.text.trim()
        val body = if (lines.isEmpty()) text else text + "\n\n" + lines.joinToString("\n")
        return LogEntry(type, title, body)
    }

    private fun whenLine(draft: LogItNowDraft, labels: LogLabels, zone: ZoneId): String? = when (draft.whenChoice) {
        null -> null
        WhenChoice.NOW -> labels.now
        WhenChoice.NOT_SURE -> labels.notSure
        WhenChoice.EARLIER -> buildString {
            append(labels.earlier)
            draft.earlierAt?.let { append(", ").append(timeFormat.format(Instant.ofEpochMilli(it).atZone(zone))) }
            if (draft.isGuess) append(" (").append(labels.guess).append(")")
        }
    }
}
