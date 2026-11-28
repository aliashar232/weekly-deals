package ca.weeklydeals.app.data.checkin

import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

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
    val claimedBy: String? = null,
    /** Submission time in epoch milliseconds. */
    val createdAt: Long
)

/** Repository boundary shared by the check-in flow and staff queue. */
interface IntakeRepository {
    suspend fun submit(answers: Map<Int, Answer>, ruleResult: RuleResult, safeContact: SafeContact): Intake
    suspend fun updateSafeContact(intakeId: String, safeContact: SafeContact): Intake?

    /** Staff queue: URGENT, then PRIORITY, then STANDARD; oldest first within a tier. */
    fun observeQueue(): Flow<List<Intake>>
    suspend fun claim(intakeId: String, staffId: String): Intake?
    suspend fun setStatus(intakeId: String, status: IntakeStatus): Intake?
    suspend fun raiseTier(intakeId: String, requested: Tier): Intake?
}

/** Queue order used by every implementation. */
val intakeQueueOrder: Comparator<Intake> =
    compareByDescending<Intake> { it.ruleResult.tier.ordinal }.thenBy { it.createdAt }

/** Fictional, in-memory implementation for UI development and previews. */
class FakeIntakeRepository(
    private val now: () -> Long = System::currentTimeMillis
) : IntakeRepository {
    private val intakes = MutableStateFlow(sampleIntakes(now()))

    override suspend fun submit(answers: Map<Int, Answer>, ruleResult: RuleResult, safeContact: SafeContact): Intake {
        val intake = Intake(
            id = UUID.randomUUID().toString(),
            answers = answers.toMap(),
            ruleResult = ruleResult,
            safeContact = safeContact,
            createdAt = now()
        )
        intakes.update { it + (intake.id to intake) }
        return intake
    }

    override suspend fun updateSafeContact(intakeId: String, safeContact: SafeContact): Intake? =
        modify(intakeId) { it.copy(safeContact = safeContact) }

    override fun observeQueue(): Flow<List<Intake>> =
        intakes.map { all -> all.values.sortedWith(intakeQueueOrder) }

    override suspend fun claim(intakeId: String, staffId: String): Intake? =
        modify(intakeId) { it.copy(status = IntakeStatus.CLAIMED, claimedBy = staffId) }

    override suspend fun setStatus(intakeId: String, status: IntakeStatus): Intake? =
        modify(intakeId) { it.copy(status = status) }

    override suspend fun raiseTier(intakeId: String, requested: Tier): Intake? =
        modify(intakeId) { old ->
            old.copy(ruleResult = old.ruleResult.copy(tier = SafetyRules.raise(old.ruleResult.tier, requested)))
        }

    private fun modify(intakeId: String, change: (Intake) -> Intake): Intake? {
        var result: Intake? = null
        intakes.update { all ->
            val old = all[intakeId] ?: return@update all.also { result = null }
            val new = change(old)
            result = new
            all + (intakeId to new)
        }
        return result
    }

    companion object {
        private const val MINUTE_MS = 60_000L

        private fun sampleIntakes(now: Long): Map<String, Intake> = listOf(
            Intake(
                id = "demo-intake-urgent",
                answers = mapOf(1 to Answer.YES),
                ruleResult = RuleResult(Tier.URGENT, listOf(PlanCard.CRISIS_MEDICAL), listOf("R1")),
                safeContact = SafeContact(SafeContact.Mode.NONE),
                createdAt = now - 12 * MINUTE_MS
            ),
            Intake(
                id = "demo-intake-priority",
                answers = mapOf(4 to Answer.YES, 5 to Answer.YES, 8 to Answer.YES),
                ruleResult = RuleResult(Tier.PRIORITY, listOf(PlanCard.AFTER_LEAVING, PlanCard.PETS), listOf("R5")),
                safeContact = SafeContact(SafeContact.Mode.CODE_WORD, codeWord = "amber"),
                createdAt = now - 40 * MINUTE_MS
            ),
            Intake(
                id = "demo-intake-standard",
                answers = emptyMap(),
                ruleResult = RuleResult(Tier.STANDARD, emptyList(), emptyList()),
                safeContact = SafeContact(SafeContact.Mode.NONE),
                createdAt = now - 180 * MINUTE_MS
            )
        ).associateBy { it.id }
    }
}
