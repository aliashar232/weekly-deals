package ca.weeklydeals.app.data.checkin

enum class Answer { YES, NO, UNSURE, SKIP }

enum class Tier { STANDARD, PRIORITY, URGENT }

enum class PlanCard {
    CRISIS_MEDICAL, FIREARM, THREAT_PLAN, AFTER_LEAVING, COERCIVE_CONTROL,
    KIDS_PLAN, PETS, SUBSTANCE_SUPPORT, STALKING_LOG,
}

data class RuleResult(
    val tier: Tier,
    val cards: List<PlanCard>,
    val triggeredRules: List<String>,
)

/**
 * Deterministic WWF check-in rules R1-R6 (Sprint 3, #129). No answers are stored here.
 *
 * Question numbers are 1-10; missing answers behave like SKIP and other keys are ignored.
 * Only matching rules raise the tier: NO and SKIP never subtract urgency. Cards are unique
 * and follow [PlanCard] declaration order; rule IDs follow R1-R6 order, independent of map order.
 * This evaluates the current answers only; [raise] preserves an existing staff-assigned tier.
 */
object SafetyRules {
    fun evaluate(answers: Map<Int, Answer>): RuleResult {
        var tier = Tier.STANDARD
        val cards = mutableSetOf<PlanCard>()
        val triggeredRules = mutableListOf<String>()

        fun trigger(id: String, minimum: Tier) {
            triggeredRules += id
            tier = raise(tier, minimum)
        }

        if (answers[1] == Answer.YES) {
            trigger("R1", Tier.URGENT)
            cards += PlanCard.CRISIS_MEDICAL
        }
        if (answers[2] == Answer.YES) {
            trigger("R2", Tier.URGENT)
            cards += PlanCard.FIREARM
        }
        if (answers[3] == Answer.YES) {
            trigger("R3", Tier.URGENT)
            cards += PlanCard.THREAT_PLAN
        }
        if (answers[4] == Answer.YES && listOf(5, 6, 10).any { answers[it] == Answer.YES }) {
            trigger("R4", Tier.URGENT)
            cards += PlanCard.AFTER_LEAVING
        }
        if ((4..10).count { answers[it] == Answer.YES } >= 3) {
            trigger("R5", Tier.PRIORITY)
        }
        val immediateCards = listOf(PlanCard.CRISIS_MEDICAL, PlanCard.FIREARM, PlanCard.THREAT_PLAN)
        if ((1..3).any { answers[it] == Answer.UNSURE }) {
            trigger("R6", Tier.PRIORITY)
            immediateCards.forEachIndexed { index, card ->
                if (answers[index + 1] == Answer.UNSURE) cards += card
            }
        }

        val questionCards = mapOf(
            4 to PlanCard.AFTER_LEAVING,
            6 to PlanCard.COERCIVE_CONTROL,
            7 to PlanCard.KIDS_PLAN,
            8 to PlanCard.PETS,
            9 to PlanCard.SUBSTANCE_SUPPORT,
            10 to PlanCard.STALKING_LOG,
        )
        questionCards.forEach { (question, card) ->
            if (answers[question] == Answer.YES || answers[question] == Answer.UNSURE) cards += card
        }
        return RuleResult(tier, PlanCard.entries.filter { it in cards }, triggeredRules.toList())
    }

    /** Staff may raise urgency, never lower it. Enum order is STANDARD < PRIORITY < URGENT. */
    fun raise(current: Tier, requested: Tier): Tier =
        if (requested.ordinal > current.ordinal) requested else current
}
