package ca.weeklydeals.app.data.chapter

import java.time.LocalDate

enum class ChapterModule {
    MoneyBenefits,
    HousingMoving,
    LegalCourt,
    FreshStart,
    ChildrenPets,
}

data class SavingsGoal(
    val goalCents: Long = 0L,
    val savedCents: Long = 0L,
)

data class CourtDateItem(
    val id: String,
    /** ISO-8601 date string: YYYY-MM-DD. */
    val date: String,
    val label: String,
) {
    fun parsedDate(): LocalDate? = runCatching { LocalDate.parse(date) }.getOrNull()
}

data class WellbeingCheckIn(
    /** ISO-8601 date string: YYYY-MM-DD. */
    val date: String,
    /** 1 (low) to 5 (steady). */
    val mood: Int,
    val note: String = "",
)

data class PersonalGoal(
    val id: String,
    val text: String,
    val done: Boolean = false,
)

data class ChapterState(
    val checkedIds: Set<String> = emptySet(),
    val savingsGoal: SavingsGoal = SavingsGoal(),
    val courtDates: List<CourtDateItem> = emptyList(),
    val wellbeing: List<WellbeingCheckIn> = emptyList(),
    val personalGoals: List<PersonalGoal> = emptyList(),
    val childSafeWord: String = "",
)

/**
 * Pure-Kotlin JSON codec for [ChapterState] so JVM unit tests do not depend on Android's org.json.
 */
internal object ChapterStateJson {
    fun encode(state: ChapterState): String {
        val sb = StringBuilder(512)
        sb.append('{')
        sb.append("\"v\":1,")
        sb.append("\"checked\":[")
        state.checkedIds.sorted().forEachIndexed { i, id ->
            if (i > 0) sb.append(',')
            appendString(sb, id)
        }
        sb.append("],\"savings\":{\"goal\":")
        sb.append(state.savingsGoal.goalCents)
        sb.append(",\"saved\":")
        sb.append(state.savingsGoal.savedCents)
        sb.append("},\"courtDates\":[")
        state.courtDates.forEachIndexed { i, item ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":"); appendString(sb, item.id)
            sb.append(",\"date\":"); appendString(sb, item.date)
            sb.append(",\"label\":"); appendString(sb, item.label)
            sb.append('}')
        }
        sb.append("],\"wellbeing\":[")
        state.wellbeing.forEachIndexed { i, item ->
            if (i > 0) sb.append(',')
            sb.append("{\"date\":"); appendString(sb, item.date)
            sb.append(",\"mood\":"); sb.append(item.mood)
            sb.append(",\"note\":"); appendString(sb, item.note)
            sb.append('}')
        }
        sb.append("],\"goals\":[")
        state.personalGoals.forEachIndexed { i, goal ->
            if (i > 0) sb.append(',')
            sb.append("{\"id\":"); appendString(sb, goal.id)
            sb.append(",\"text\":"); appendString(sb, goal.text)
            sb.append(",\"done\":"); sb.append(goal.done)
            sb.append('}')
        }
        sb.append("],\"childSafeWord\":"); appendString(sb, state.childSafeWord)
        sb.append('}')
        return sb.toString()
    }

    @Suppress("UNCHECKED_CAST")
    fun decode(json: String): ChapterState {
        val root = Parser(json).parseValue() as? Map<String, Any?> ?: return ChapterState()
        val checked = (root["checked"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?.toSet()
            ?: emptySet()
        val savingsObj = root["savings"] as? Map<String, Any?>
        val savings = SavingsGoal(
            goalCents = (savingsObj?.get("goal") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
            savedCents = (savingsObj?.get("saved") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
        )
        val courtDates = (root["courtDates"] as? List<*>)
            ?.mapNotNull { entry ->
                val map = entry as? Map<String, Any?> ?: return@mapNotNull null
                val id = map["id"] as? String ?: return@mapNotNull null
                val date = map["date"] as? String ?: return@mapNotNull null
                val label = map["label"] as? String ?: return@mapNotNull null
                CourtDateItem(id = id, date = date, label = label)
            }
            ?: emptyList()
        val wellbeing = (root["wellbeing"] as? List<*>)
            ?.mapNotNull { entry ->
                val map = entry as? Map<String, Any?> ?: return@mapNotNull null
                val date = map["date"] as? String ?: return@mapNotNull null
                val mood = (map["mood"] as? Number)?.toInt()?.coerceIn(1, 5) ?: return@mapNotNull null
                val note = map["note"] as? String ?: ""
                WellbeingCheckIn(date = date, mood = mood, note = note)
            }
            ?: emptyList()
        val goals = (root["goals"] as? List<*>)
            ?.mapNotNull { entry ->
                val map = entry as? Map<String, Any?> ?: return@mapNotNull null
                val id = map["id"] as? String ?: return@mapNotNull null
                val text = map["text"] as? String ?: return@mapNotNull null
                val done = map["done"] as? Boolean ?: false
                PersonalGoal(id = id, text = text, done = done)
            }
            ?: emptyList()
        val childSafeWord = root["childSafeWord"] as? String ?: ""
        return ChapterState(
            checkedIds = checked,
            savingsGoal = savings,
            courtDates = courtDates,
            wellbeing = wellbeing,
            personalGoals = goals,
            childSafeWord = childSafeWord,
        )
    }

    private fun appendString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= s.length) error("Unexpected end of JSON")
            return when (val ch = s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                '-', in '0'..'9' -> parseNumber()
                else -> error("Unexpected char '$ch' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++
            skipWs()
            val map = LinkedHashMap<String, Any?>()
            if (pos < s.length && s[pos] == '}') { pos++; return map }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                require(pos < s.length && s[pos] == ':') { "Expected ':' at $pos" }
                pos++
                map[key] = parseValue()
                skipWs()
                when {
                    pos < s.length && s[pos] == ',' -> pos++
                    pos < s.length && s[pos] == '}' -> { pos++; return map }
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++
            skipWs()
            val list = ArrayList<Any?>()
            if (pos < s.length && s[pos] == ']') { pos++; return list }
            while (true) {
                list.add(parseValue())
                skipWs()
                when {
                    pos < s.length && s[pos] == ',' -> pos++
                    pos < s.length && s[pos] == ']' -> { pos++; return list }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            require(pos < s.length && s[pos] == '"') { "Expected '\"' at $pos" }
            pos++
            val sb = StringBuilder()
            while (pos < s.length) {
                val ch = s[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    require(pos < s.length) { "Truncated escape" }
                    when (val esc = s[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            require(pos + 4 <= s.length) { "Truncated unicode escape" }
                            sb.append(s.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("Unknown escape \\$esc")
                    }
                } else {
                    sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun parseNumber(): Long {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos] in '0'..'9') pos++
            return s.substring(start, pos).toLong()
        }

        private fun expect(lit: String) {
            require(s.startsWith(lit, pos)) { "Expected '$lit' at $pos" }
            pos += lit.length
        }

        private fun skipWs() {
            while (pos < s.length && s[pos] in " \t\r\n") pos++
        }
    }
}
