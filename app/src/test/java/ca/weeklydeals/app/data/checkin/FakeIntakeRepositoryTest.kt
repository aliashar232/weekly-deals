package ca.weeklydeals.app.data.checkin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeIntakeRepositoryTest {
    @Test fun startsWithThreeFictionalSamples() { val repo = FakeIntakeRepository(); assertEquals(3, repo.observeQueue().size); assertTrue(repo.observeQueue().all { it.id.startsWith("demo-intake-") }) }
    @Test fun queueShowsHighestTierFirst() = assertEquals(Tier.URGENT, FakeIntakeRepository().observeQueue().first().ruleResult.tier)
    @Test fun submitAddsAnIntake() { val repo = FakeIntakeRepository(); val saved = repo.submit(mapOf(1 to Answer.NO), RuleResult(Tier.STANDARD, emptyList(), emptyList()), SafeContact(SafeContact.Mode.NONE)); assertEquals(saved, repo.observeQueue().first { it.id == saved.id }) }
    @Test fun updateSafeContactChangesOnlyContact() { val repo = FakeIntakeRepository(); val updated = repo.updateSafeContact("demo-intake-standard", SafeContact(SafeContact.Mode.CODE_WORD, codeWord = "green")); assertEquals("green", updated?.safeContact?.codeWord) }
    @Test fun updateMissingContactReturnsNull() = assertNull(FakeIntakeRepository().updateSafeContact("missing", SafeContact(SafeContact.Mode.NONE)))
    @Test fun claimAssignsStaffAndStatus() { val claimed = FakeIntakeRepository().claim("demo-intake-standard", "fictional-worker"); assertEquals("fictional-worker", claimed?.claimedBy); assertEquals(IntakeStatus.CLAIMED, claimed?.status) }
    @Test fun setStatusChangesStatus() = assertEquals(IntakeStatus.CONTACTED, FakeIntakeRepository().setStatus("demo-intake-standard", IntakeStatus.CONTACTED)?.status)
    @Test fun raiseTierOnlyMovesUp() { val repo = FakeIntakeRepository(); val result = repo.raiseTier("demo-intake-urgent", Tier.STANDARD); assertEquals(Tier.URGENT, result?.ruleResult?.tier) }
    @Test fun raiseTierCanIncreaseTier() = assertEquals(Tier.URGENT, FakeIntakeRepository().raiseTier("demo-intake-standard", Tier.URGENT)?.ruleResult?.tier)
    @Test fun unknownIntakeOperationsReturnNull() { val repo = FakeIntakeRepository(); assertNull(repo.claim("missing", "worker")); assertNull(repo.setStatus("missing", IntakeStatus.CLOSED)); assertNull(repo.raiseTier("missing", Tier.PRIORITY)) }
}
