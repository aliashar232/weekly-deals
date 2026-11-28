package ca.weeklydeals.app.data.checkin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyRulesTest {
    @Test
    fun `no answers defaults to standard without cards or rules`() {
        assertEquals(RuleResult(Tier.STANDARD, emptyList(), emptyList()), SafetyRules.evaluate(emptyMap()))
    }

    @Test
    fun `all skips defaults to standard`() {
        assertEquals(SafetyRules.evaluate(emptyMap()), SafetyRules.evaluate((1..10).associateWith { Answer.SKIP }))
    }

    @Test
    fun `all no answers defaults to standard`() {
        assertEquals(SafetyRules.evaluate(emptyMap()), SafetyRules.evaluate((1..10).associateWith { Answer.NO }))
    }

    @Test
    fun `R1 strangulation yes is urgent with medical card`() {
        assertResult(mapOf(1 to Answer.YES), Tier.URGENT, listOf(PlanCard.CRISIS_MEDICAL), listOf("R1"))
    }

    @Test
    fun `R2 weapon yes is urgent with firearm card`() {
        assertResult(mapOf(2 to Answer.YES), Tier.URGENT, listOf(PlanCard.FIREARM), listOf("R2"))
    }

    @Test
    fun `R3 threat yes is urgent with threat plan`() {
        assertResult(mapOf(3 to Answer.YES), Tier.URGENT, listOf(PlanCard.THREAT_PLAN), listOf("R3"))
    }

    @Test
    fun `R4 separation and worsening is urgent`() {
        assertResult(mapOf(4 to Answer.YES, 5 to Answer.YES), Tier.URGENT, listOf(PlanCard.AFTER_LEAVING), listOf("R4"))
    }

    @Test
    fun `R4 separation and control is urgent`() {
        assertResult(mapOf(4 to Answer.YES, 6 to Answer.YES), Tier.URGENT,
            listOf(PlanCard.AFTER_LEAVING, PlanCard.COERCIVE_CONTROL), listOf("R4"))
    }

    @Test
    fun `R4 separation and stalking is urgent`() {
        assertResult(mapOf(4 to Answer.YES, 10 to Answer.YES), Tier.URGENT,
            listOf(PlanCard.AFTER_LEAVING, PlanCard.STALKING_LOG), listOf("R4"))
    }

    @Test
    fun `R4 requires yes rather than unsure for both parts`() {
        for (question in listOf(5, 6, 10)) {
            assertEquals(Tier.STANDARD, SafetyRules.evaluate(mapOf(4 to Answer.UNSURE, question to Answer.YES)).tier)
            assertEquals(Tier.STANDARD, SafetyRules.evaluate(mapOf(4 to Answer.YES, question to Answer.UNSURE)).tier)
        }
    }

    @Test
    fun `separation alone pins a card without raising tier`() {
        assertResult(mapOf(4 to Answer.YES), Tier.STANDARD, listOf(PlanCard.AFTER_LEAVING), emptyList())
    }

    @Test
    fun `R5 exactly three yes answers across Q4 to Q10 gives priority`() {
        assertResult(mapOf(7 to Answer.YES, 8 to Answer.YES, 9 to Answer.YES), Tier.PRIORITY,
            listOf(PlanCard.KIDS_PLAN, PlanCard.PETS, PlanCard.SUBSTANCE_SUPPORT), listOf("R5"))
    }

    @Test
    fun `R5 two yes answers stay below threshold`() {
        assertEquals(Tier.STANDARD, SafetyRules.evaluate(mapOf(7 to Answer.YES, 8 to Answer.YES)).tier)
    }

    @Test
    fun `R5 more than three yes answers still gives priority without R4`() {
        val result = SafetyRules.evaluate((5..10).associateWith { Answer.YES })
        assertEquals(Tier.PRIORITY, result.tier)
        assertEquals(listOf("R5"), result.triggeredRules)
    }

    @Test
    fun `R5 counts Q4 and Q10 inclusively`() {
        val result = SafetyRules.evaluate(mapOf(4 to Answer.YES, 7 to Answer.YES, 10 to Answer.YES))
        assertEquals(listOf("R4", "R5"), result.triggeredRules)
    }

    @Test
    fun `R5 excludes Q1 to Q3 from its count`() {
        assertEquals(listOf("R1", "R2", "R3"), SafetyRules.evaluate((1..3).associateWith { Answer.YES }).triggeredRules)
    }

    @Test
    fun `unsure answers do not count toward R5`() {
        assertEquals(emptyList<String>(), SafetyRules.evaluate((4..10).associateWith { Answer.UNSURE }).triggeredRules)
    }

    @Test
    fun `R6 unsure Q1 gives priority and medical card`() {
        assertResult(mapOf(1 to Answer.UNSURE), Tier.PRIORITY, listOf(PlanCard.CRISIS_MEDICAL), listOf("R6"))
    }

    @Test
    fun `R6 unsure Q2 gives priority and firearm card`() {
        assertResult(mapOf(2 to Answer.UNSURE), Tier.PRIORITY, listOf(PlanCard.FIREARM), listOf("R6"))
    }

    @Test
    fun `R6 unsure Q3 gives priority and threat card`() {
        assertResult(mapOf(3 to Answer.UNSURE), Tier.PRIORITY, listOf(PlanCard.THREAT_PLAN), listOf("R6"))
    }

    @Test
    fun `R6 records one rule with all applicable cards`() {
        assertResult((1..3).associateWith { Answer.UNSURE }, Tier.PRIORITY,
            listOf(PlanCard.CRISIS_MEDICAL, PlanCard.FIREARM, PlanCard.THREAT_PLAN), listOf("R6"))
    }

    @Test
    fun `priority rules cannot lower an urgent result`() {
        val result = SafetyRules.evaluate(mapOf(1 to Answer.YES, 2 to Answer.UNSURE,
            7 to Answer.YES, 8 to Answer.YES, 9 to Answer.YES))
        assertEquals(Tier.URGENT, result.tier)
        assertEquals(listOf("R1", "R5", "R6"), result.triggeredRules)
    }

    @Test
    fun `yes and unsure select the exact optional question cards`() {
        val expected = mapOf(4 to PlanCard.AFTER_LEAVING, 6 to PlanCard.COERCIVE_CONTROL,
            7 to PlanCard.KIDS_PLAN, 8 to PlanCard.PETS, 9 to PlanCard.SUBSTANCE_SUPPORT, 10 to PlanCard.STALKING_LOG)
        for ((question, card) in expected) {
            for (answer in listOf(Answer.YES, Answer.UNSURE)) {
                assertResult(mapOf(question to answer), Tier.STANDARD, listOf(card), emptyList())
            }
        }
    }

    @Test
    fun `no and skip never select cards`() {
        for (question in 1..10) {
            for (answer in listOf(Answer.NO, Answer.SKIP)) {
                assertResult(mapOf(question to answer), Tier.STANDARD, emptyList(), emptyList())
            }
        }
    }

    @Test
    fun `Q5 has no standalone card`() {
        for (answer in Answer.entries) assertEquals(emptyList<PlanCard>(), SafetyRules.evaluate(mapOf(5 to answer)).cards)
    }

    @Test
    fun `combined rules return unique cards in declaration order`() {
        assertResult((1..10).associateWith { Answer.YES }, Tier.URGENT, PlanCard.entries.toList(),
            listOf("R1", "R2", "R3", "R4", "R5"))
    }

    @Test
    fun `input order does not affect results`() {
        val answers = linkedMapOf(10 to Answer.YES, 9 to Answer.YES, 4 to Answer.YES,
            3 to Answer.UNSURE, 2 to Answer.YES, 1 to Answer.YES)
        assertEquals(SafetyRules.evaluate(answers), SafetyRules.evaluate(answers.entries.reversed().associate { it.toPair() }))
    }

    @Test
    fun `adding skips for unanswered questions never lowers or changes a result`() {
        for (bits in 0 until (1 shl 10)) {
            val answers = (1..10).filter { bits and (1 shl (it - 1)) != 0 }.associateWith { Answer.YES }
            val withSkips = (1..10).associateWith { answers[it] ?: Answer.SKIP }
            assertEquals(SafetyRules.evaluate(answers), SafetyRules.evaluate(withSkips))
        }
    }

    @Test
    fun `questions outside the defined range do not affect evaluation`() {
        assertResult(mapOf(-1 to Answer.YES, 0 to Answer.YES, 11 to Answer.YES, 12 to Answer.UNSURE),
            Tier.STANDARD, emptyList(), emptyList())
    }

    @Test
    fun `evaluation does not change the input or retain answers between calls`() {
        val answers = mutableMapOf(1 to Answer.YES)
        val result = SafetyRules.evaluate(answers)
        assertEquals(mapOf(1 to Answer.YES), answers)
        answers.clear()
        assertEquals(Tier.URGENT, result.tier)
        assertEquals(listOf(PlanCard.CRISIS_MEDICAL), result.cards)
        assertEquals(Tier.STANDARD, SafetyRules.evaluate(answers).tier)
    }

    @Test
    fun `raise returns the higher tier for all nine combinations`() {
        val expected = listOf(
            listOf(Tier.STANDARD, Tier.PRIORITY, Tier.URGENT),
            listOf(Tier.PRIORITY, Tier.PRIORITY, Tier.URGENT),
            listOf(Tier.URGENT, Tier.URGENT, Tier.URGENT),
        )
        for ((row, current) in Tier.entries.withIndex()) {
            for ((column, requested) in Tier.entries.withIndex()) {
                assertEquals(expected[row][column], SafetyRules.raise(current, requested))
            }
        }
    }

    @Test
    fun `adding a yes answer never lowers the tier across all yes skip combinations`() {
        for (bits in 0 until (1 shl 10)) {
            val answers = (1..10).associateWith { if (bits and (1 shl (it - 1)) != 0) Answer.YES else Answer.SKIP }
            val current = SafetyRules.evaluate(answers).tier
            for (question in 1..10) {
                assertTrue(SafetyRules.evaluate(answers + (question to Answer.YES)).tier.ordinal >= current.ordinal)
            }
        }
    }

    private fun assertResult(answers: Map<Int, Answer>, tier: Tier, cards: List<PlanCard>, rules: List<String>) {
        assertEquals(RuleResult(tier, cards, rules), SafetyRules.evaluate(answers))
    }
}
