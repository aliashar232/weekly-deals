package ca.weeklydeals.app.data.supportchat

/** One turn of the "Talk it through" chat. Held in memory only. */
data class ChatTurn(val fromUser: Boolean, val text: String)

/** Pure logic for the opt-in support chat: history trimming, the callable payload, the personal-info filter and plain text. */
object SupportChat {
    const val MAX_TURNS = 6
    const val MAX_INPUT_LENGTH = 600
    const val TIMEOUT_MS = 20_000

    /** The last [max] turns, oldest first. */
    fun trimHistory(history: List<ChatTurn>, max: Int = MAX_TURNS): List<ChatTurn> = history.takeLast(max)

    /**
     * The `talkItThrough` callable's input: the last six turns only. The system prompt, model and API key
     * live on the server (#135); no account data or identifiers are added here.
     */
    fun callablePayload(history: List<ChatTurn>): Map<String, Any> = mapOf(
        "turns" to trimHistory(history).map { mapOf("fromUser" to it.fromUser, "text" to it.text.take(MAX_INPUT_LENGTH * 3)) },
    )

    /** The chat shows plain text: drop Markdown emphasis and headings, and turn list markers into bullets. */
    fun plainText(markdown: String): String = markdown
        .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
        .replace(Regex("__(.+?)__"), "$1")
        .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s*"), "")
        .replace(Regex("(?m)^(\\s*)[*-]\\s+"), "$1• ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val SIX_DIGITS = Regex("(?<!\\d)\\d{6}(?!\\d)")
    private val PHONE = Regex("(?<!\\d)(?:\\+?1[\\s.-]?)?\\(?\\d{3}\\)?[\\s.-]\\d{3}[\\s.-]\\d{4}(?!\\d)")
    private val ADDRESS = Regex(
        "\\b\\d{1,6}\\s+(?:[A-Za-z0-9.']+\\s+){0,3}(?:street|st|avenue|ave|road|rd|drive|dr|boulevard|blvd|lane|ln|way|" +
            "crescent|cres|court|ct|place|pl|trail|terrace)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val POSTAL = Regex("\\b[ABCEGHJ-NPRSTVXY]\\d[A-Z][ -]?\\d[A-Z]\\d\\b", RegexOption.IGNORE_CASE)

    /** True when [text] looks like it contains an email, phone, 6-digit number, street address or postal code. */
    fun containsPersonalInfo(text: String): Boolean =
        EMAIL.containsMatchIn(text) || SIX_DIGITS.containsMatchIn(text) || PHONE.containsMatchIn(text) ||
            ADDRESS.containsMatchIn(text) || POSTAL.containsMatchIn(text)
}
