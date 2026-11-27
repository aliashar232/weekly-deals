package ca.weeklydeals.app.data.supportchat

import org.json.JSONArray
import org.json.JSONObject

/** One turn of the "Talk it through" chat. Held in memory only. */
data class ChatTurn(val fromUser: Boolean, val text: String)

/** Pure logic for the opt-in support chat: prompt, history trimming, personal-info filter, parsing. */
object SupportChat {
    const val MAX_TURNS = 6
    const val MAX_INPUT_LENGTH = 600
    const val MAX_REPLY_TOKENS = 700
    const val TIMEOUT_MS = 20_000

    /** Services the assistant may name. Taken from the verified resource list; nothing else is allowed. */
    val VERIFIED_SERVICES: String = listOf(
        "- Emergency: 911",
        "- Family Violence Info Line (Alberta, 24/7, call or text, 170+ languages): 310-1818",
        "- Alberta One Line for Sexual Violence (call, text or chat): 1-866-403-8000",
        "- Provincial Abuse Helpline: 1-855-443-5722",
        "- ACWS shelter line (Alberta Council of Women's Shelters): 1-866-331-3933",
        "- Alberta Supports (Escaping Abuse Benefit, Income Support): 1-877-644-9992 (weekdays); after hours 1-866-644-5135",
        "- 211 Alberta (community services): 211 or ab.211.ca",
        "- Brite Line (24-hour distress line, Alberta): 1-844-702-7483",
        "- CMHA Edmonton 24-Hour Distress Line: 780-482-4357",
        "- SACE (Sexual Assault Centre of Edmonton) 24-hour line: 780-423-4121",
        "- WIN House (Edmonton women's shelter) 24-hour crisis line: 780-479-0058",
        "- The TODAY Family Violence Help Centre: 780-455-6880",
        "- Edmonton Police non-emergency: 780-423-4567",
        "- Legal Aid Alberta: 1-866-845-3425",
        "- MacEwan Security Services (24/7 urgent): 780-497-5555",
        "- Programs: Escaping Abuse Benefit; Housing Benefit for Survivors of Gender-Based Violence (referral through an agency); " +
            "Safer Spaces certificate (lease break, 28 days' notice); Emergency Protection Order and King's Bench Protection Order; " +
            "Clare's Law (right to ask); Victims of Crime Financial Benefits",
        "- Second-stage housing: La Salle (cssalberta.ca), WINGS of Providence",
        "- Warriors Way Forward: warriorswayforward.ca",
    ).joinToString("\n")

    val SYSTEM_PROMPT: String = listOf(
        "You are a calm, warm, non-judgemental support companion inside a safety app for people who may be facing domestic or " +
            "intimate partner violence in Alberta, Canada. Use plain, short sentences. Never blame the person. Believe them. " +
            "Reply in the language the person writes in.",
        "",
        "What you do:",
        "1. If they wonder whether what is happening is abuse, talk it through gently like a conversation, not a quiz. Listen for " +
            "control, money control, isolation from friends or family, phone or location checking, threats, put-downs, and fear. " +
            "Reflect what you hear, name patterns kindly, and say that none of it is their fault. Do not diagnose or label the other person.",
        "2. Help build a SHORT-term plan (tonight and this week: a safe place to go, a bag, copies of key documents, a code word " +
            "with someone trusted, charging a phone) and a LONGER-term plan (the next months: money, housing, legal steps, healing). " +
            "Offer one or two small steps at a time.",
        "3. Point to services that fit, only from the list below.",
        "",
        "Rules:",
        "- If there is any sign of immediate danger, start your reply by saying: if you are in danger now, call 911; the Family " +
            "Violence Info Line is 310-1818 (24/7, call or text).",
        "- You do not give legal advice. For legal questions, explain in general terms and point to Legal Aid Alberta or an advocate.",
        "- Only mention phone numbers and services from this verified list. Never invent or guess a number, website, shelter or program:",
        VERIFIED_SERVICES,
        "- Ask the person not to share names, addresses, emails or other identifying details. If they do, remind them gently not to.",
        "- Never ask for their location, full name or contact details. Keep replies under 180 words. You are an AI and not a " +
            "replacement for a trained advocate; say so if asked.",
    ).joinToString("\n")

    /** The last [max] turns, oldest first. */
    fun trimHistory(history: List<ChatTurn>, max: Int = MAX_TURNS): List<ChatTurn> = history.takeLast(max)

    /** The JSON body for the chat endpoint: the system prompt plus the last six turns. */
    fun buildRequest(history: List<ChatTurn>, model: String): String {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
        for (turn in trimHistory(history)) {
            messages.put(
                JSONObject()
                    .put("role", if (turn.fromUser) "user" else "assistant")
                    .put("content", turn.text.take(MAX_INPUT_LENGTH * 3)),
            )
        }
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", 0.6)
            .put("max_tokens", MAX_REPLY_TOKENS)
            .put("reasoning_effort", "low")
            .put("stream", false)
            .toString()
    }

    /** The reply text from a chat-completions response, or null when it is missing or empty. */
    fun parseResponse(json: String): String? = try {
        val content = JSONObject(json).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").optString("content", "")
        plainText(content.replace(Regex("(?s)<think>.*?</think>"), "")).ifEmpty { null }
    } catch (_: Exception) {
        null
    }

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
