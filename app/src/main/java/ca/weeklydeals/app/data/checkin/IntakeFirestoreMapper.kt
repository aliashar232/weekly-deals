package ca.weeklydeals.app.data.checkin

/**
 * Field mapping for `intakes/{intakeId}` (#127). Pure, so it is unit-tested without Firestore.
 * The shape matches firebase/firestore.rules: answers `q1`..`q10` as yes/no/unsure/skip, lowercase tier,
 * safeContact mode `call_text` / `code_word` / `none`, status `new` / `claimed` / `contacted` / `closed`.
 * Plan cards are not stored; they are recomputed from the answers when staff read an intake.
 */
object IntakeFirestoreMapper {
    const val COLLECTION = "intakes"
    const val VERSION = 1L
    private const val MAX_RULES = 20
    private const val MAX_PHONE = 32
    private const val MAX_SAFE_TIMES = 120
    private const val MAX_CODE_WORD = 40

    /** Every field of a new intake except the two server timestamps, which the repository adds. */
    fun createFields(ownerUid: String, answers: Map<Int, Answer>, ruleResult: RuleResult, safeContact: SafeContact): Map<String, Any> =
        mapOf(
            "ownerUid" to ownerUid,
            "answers" to answerFields(answers),
            "tier" to tierValue(ruleResult.tier),
            "triggeredRules" to ruleResult.triggeredRules.take(MAX_RULES),
            "safeContact" to safeContactFields(safeContact),
            "status" to statusValue(IntakeStatus.NEW),
            "version" to VERSION,
        )

    fun answerFields(answers: Map<Int, Answer>): Map<String, String> =
        answers.filterKeys { it in 1..10 }.entries.associate { (question, answer) -> "q$question" to answer.name.lowercase() }

    /** Blank optional fields are left out; over-long ones are trimmed to the rules' limits. */
    fun safeContactFields(contact: SafeContact): Map<String, String> = buildMap {
        put("mode", contact.mode.name.lowercase())
        contact.phone.clean(MAX_PHONE)?.let { put("phone", it) }
        contact.safeTimes.clean(MAX_SAFE_TIMES)?.let { put("safeTimes", it) }
        contact.codeWord.clean(MAX_CODE_WORD)?.let { put("codeWord", it) }
    }

    fun tierValue(tier: Tier): String = tier.name.lowercase()

    fun statusValue(status: IntakeStatus): String = status.name.lowercase()

    /** An [Intake] from stored fields, or null when the document is not a valid intake. */
    fun fromFields(id: String, data: Map<String, Any?>, createdAtMillis: Long): Intake? {
        val answers = (data["answers"] as? Map<*, *>)?.entries?.mapNotNull { (key, value) ->
            val question = (key as? String)?.removePrefix("q")?.toIntOrNull()?.takeIf { it in 1..10 }
            val answer = Answer.entries.firstOrNull { it.name.equals(value as? String, ignoreCase = true) }
            if (question != null && answer != null) question to answer else null
        }?.toMap() ?: return null
        val tier = enumOrNull<Tier>(data["tier"]) ?: return null
        val status = enumOrNull<IntakeStatus>(data["status"]) ?: return null
        val contact = data["safeContact"] as? Map<*, *> ?: return null
        val mode = enumOrNull<SafeContact.Mode>(contact["mode"]) ?: return null
        val rules = (data["triggeredRules"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        return Intake(
            id = id,
            answers = answers,
            ruleResult = RuleResult(tier, SafetyRules.evaluate(answers).cards, rules),
            safeContact = SafeContact(mode, contact["phone"] as? String, contact["safeTimes"] as? String, contact["codeWord"] as? String),
            status = status,
            claimedBy = data["claimedBy"] as? String,
            createdAt = createdAtMillis,
        )
    }

    private inline fun <reified T : Enum<T>> enumOrNull(value: Any?): T? =
        enumValues<T>().firstOrNull { it.name.equals(value as? String, ignoreCase = true) }

    private fun String?.clean(max: Int): String? = this?.trim()?.take(max)?.ifEmpty { null }
}
