package ca.weeklydeals.app.data.checkin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** #127: the stored shape must match firebase/firestore.rules (see functions/test/rules/intakes.rules.test.ts). */
class IntakeFirestoreMapperTest {
    private val answers = mapOf(1 to Answer.YES, 4 to Answer.UNSURE, 8 to Answer.SKIP)
    private val result = SafetyRules.evaluate(answers)

    @Test fun createFieldsUseTheRulesShape() {
        val fields = IntakeFirestoreMapper.createFields("owner", answers, result, SafeContact(SafeContact.Mode.CALL_TEXT, phone = " 780-555-0100 "))
        assertEquals(setOf("ownerUid", "answers", "tier", "triggeredRules", "safeContact", "status", "version"), fields.keys)
        assertEquals("owner", fields["ownerUid"])
        assertEquals(mapOf("q1" to "yes", "q4" to "unsure", "q8" to "skip"), fields["answers"])
        assertEquals(result.tier.name.lowercase(), fields["tier"])
        assertEquals("new", fields["status"])
        assertEquals(1L, fields["version"])
        assertEquals(mapOf("mode" to "call_text", "phone" to "780-555-0100"), fields["safeContact"])
        assertFalse("claimedBy" in fields)
    }

    @Test fun outOfRangeQuestionsAndExtraRulesAreDropped() {
        val fields = IntakeFirestoreMapper.createFields("o", mapOf(0 to Answer.YES, 11 to Answer.NO, 10 to Answer.NO),
            RuleResult(Tier.URGENT, emptyList(), (1..30).map { "R$it" }), SafeContact(SafeContact.Mode.NONE))
        assertEquals(mapOf("q10" to "no"), fields["answers"])
        assertEquals(20, (fields["triggeredRules"] as List<*>).size)
        assertEquals("urgent", fields["tier"])
    }

    @Test fun safeContactLeavesOutBlanksAndTrimsToLimits() {
        assertEquals(mapOf("mode" to "none"), IntakeFirestoreMapper.safeContactFields(SafeContact(SafeContact.Mode.NONE, phone = "  ", codeWord = "")))
        val long = IntakeFirestoreMapper.safeContactFields(SafeContact(SafeContact.Mode.CODE_WORD, codeWord = "x".repeat(60), safeTimes = "y".repeat(200)))
        assertEquals("code_word", long["mode"])
        assertEquals(40, long["codeWord"]!!.length)
        assertEquals(120, long["safeTimes"]!!.length)
    }

    @Test fun storedFieldsReadBackForStaffWithRecomputedCards() {
        val stored = mapOf(
            "ownerUid" to "owner",
            "answers" to mapOf("q1" to "yes", "q4" to "unsure", "q8" to "skip", "q99" to "yes", "q2" to "maybe"),
            "tier" to "urgent",
            "triggeredRules" to listOf("R1"),
            "safeContact" to mapOf("mode" to "code_word", "codeWord" to "amber"),
            "status" to "claimed",
            "claimedBy" to "staff-1",
        )
        val intake = IntakeFirestoreMapper.fromFields("i1", stored, 1_000L)!!
        assertEquals(answers, intake.answers)
        assertEquals(Tier.URGENT, intake.ruleResult.tier)
        assertEquals(result.cards, intake.ruleResult.cards)
        assertEquals(listOf("R1"), intake.ruleResult.triggeredRules)
        assertEquals(SafeContact(SafeContact.Mode.CODE_WORD, codeWord = "amber"), intake.safeContact)
        assertEquals(IntakeStatus.CLAIMED, intake.status)
        assertEquals("staff-1", intake.claimedBy)
        assertEquals(1_000L, intake.createdAt)
    }

    @Test fun roundTripKeepsWhatStaffNeed() {
        val contact = SafeContact(SafeContact.Mode.CALL_TEXT, phone = "780-555-0100", safeTimes = "after 3pm")
        val stored = IntakeFirestoreMapper.createFields("o", answers, result, contact)
        val intake = IntakeFirestoreMapper.fromFields("i1", stored, 5L)!!
        assertEquals(answers, intake.answers)
        assertEquals(result, intake.ruleResult)
        assertEquals(contact, intake.safeContact)
        assertEquals(IntakeStatus.NEW, intake.status)
        assertNull(intake.claimedBy)
    }

    @Test fun invalidDocumentsAreSkipped() {
        val good = IntakeFirestoreMapper.createFields("o", answers, result, SafeContact(SafeContact.Mode.NONE))
        assertNull(IntakeFirestoreMapper.fromFields("x", good - "answers", 0))
        assertNull(IntakeFirestoreMapper.fromFields("x", good + ("tier" to "critical"), 0))
        assertNull(IntakeFirestoreMapper.fromFields("x", good + ("status" to "archived"), 0))
        assertNull(IntakeFirestoreMapper.fromFields("x", good + ("safeContact" to mapOf("mode" to "pigeon")), 0))
    }

    @Test fun queueOrderIsUrgentFirstThenOldest() {
        fun intake(id: String, tier: Tier, at: Long) = Intake(id, emptyMap(), RuleResult(tier, emptyList(), emptyList()), SafeContact(SafeContact.Mode.NONE), createdAt = at)
        val sorted = listOf(intake("s", Tier.STANDARD, 1), intake("u-new", Tier.URGENT, 9), intake("p", Tier.PRIORITY, 2), intake("u-old", Tier.URGENT, 3))
            .sortedWith(intakeQueueOrder).map { it.id }
        assertEquals(listOf("u-old", "u-new", "p", "s"), sorted)
    }
}
