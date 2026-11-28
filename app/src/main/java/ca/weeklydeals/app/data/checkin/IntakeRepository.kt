package ca.weeklydeals.app.data.checkin

import java.util.UUID

/** How a worker may contact the person who submitted an intake. */
data class SafeContact(
    val mode: Mode,
    val phone: String? = null,
    val safeTimes: String? = null,
    val codeWord: String? = null
) {
    enum class Mode { CALL_TEXT, CODE_WORD, NONE }
}

enum class IntakeStatus { NEW, CLAIMED, CONTACTED, CLOSED }

data class Intake(
    val id: String,
    val answers: Map<Int, Answer>,
    val ruleResult: RuleResult,
    val safeContact: SafeContact,
    val status: IntakeStatus = IntakeStatus.NEW,
    val claimedBy: String? = null
)

/** Repository boundary shared by the check-in flow and staff queue. */
interface IntakeRepository {
    fun submit(answers: Map<Int, Answer>, ruleResult: RuleResult, safeContact: SafeContact): Intake
    fun updateSafeContact(intakeId: String, safeContact: SafeContact): Intake?
    fun observeQueue(): List<Intake>
    fun claim(intakeId: String, staffId: String): Intake?
    fun setStatus(intakeId: String, status: IntakeStatus): Intake?
    fun raiseTier(intakeId: String, requested: Tier): Intake?
}

/** Fictional, in-memory implementation for UI development and previews. */
class FakeIntakeRepository : IntakeRepository {
    private val intakes = linkedMapOf<String, Intake>().apply {
        putAll(sampleIntakes())
    }

    override fun submit(answers: Map<Int, Answer>, ruleResult: RuleResult, safeContact: SafeContact): Intake {
        val intake = Intake(UUID.randomUUID().toString(), answers.toMap(), ruleResult, safeContact)
        intakes[intake.id] = intake
        return intake
    }

    override fun updateSafeContact(intakeId: String, safeContact: SafeContact): Intake? =
        intakes[intakeId]?.copy(safeContact = safeContact)?.also { intakes[intakeId] = it }

    override fun observeQueue(): List<Intake> = intakes.values.sortedWith(
        compareByDescending<Intake> { it.ruleResult.tier.ordinal }.thenBy { it.id }
    )

    override fun claim(intakeId: String, staffId: String): Intake? = intakes[intakeId]
        ?.copy(status = IntakeStatus.CLAIMED, claimedBy = staffId)
        ?.also { intakes[intakeId] = it }

    override fun setStatus(intakeId: String, status: IntakeStatus): Intake? = intakes[intakeId]
        ?.copy(status = status)
        ?.also { intakes[intakeId] = it }

    override fun raiseTier(intakeId: String, requested: Tier): Intake? = intakes[intakeId]
        ?.let { old -> old.copy(ruleResult = old.ruleResult.copy(tier = SafetyRules.raise(old.ruleResult.tier, requested))) }
        ?.also { intakes[intakeId] = it }

    companion object {
        private fun sampleIntakes(): Map<String, Intake> {
            val examples = listOf(
                Intake("demo-intake-urgent", mapOf(1 to Answer.YES), RuleResult(Tier.URGENT, listOf(PlanCard.CRISIS_MEDICAL), listOf("R1")), SafeContact(SafeContact.Mode.NONE)),
                Intake("demo-intake-priority", mapOf(4 to Answer.YES, 5 to Answer.YES, 8 to Answer.YES), RuleResult(Tier.PRIORITY, listOf(PlanCard.AFTER_LEAVING, PlanCard.PETS), listOf("R5")), SafeContact(SafeContact.Mode.CODE_WORD, codeWord = "amber")),
                Intake("demo-intake-standard", emptyMap(), RuleResult(Tier.STANDARD, emptyList(), emptyList()), SafeContact(SafeContact.Mode.NONE))
            )
            return examples.associateBy { it.id }
        }
    }
}
