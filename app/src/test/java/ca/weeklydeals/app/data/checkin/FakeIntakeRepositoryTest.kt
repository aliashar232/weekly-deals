package ca.weeklydeals.app.data.checkin

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeIntakeRepositoryTest {
    private val start = 1_800_000_000_000L
    private var clock = start
    private fun repo() = FakeIntakeRepository(now = { clock })
    private fun result(tier: Tier) = RuleResult(tier, emptyList(), emptyList())
    private val noContact = SafeContact(SafeContact.Mode.NONE)

    @Test fun startsWithThreeFictionalSamplesWithFixedTimes() = runTest {
        val queue = repo().observeQueue().first()
        assertEquals(3, queue.size)
        assertTrue(queue.all { it.id.startsWith("demo-intake-") })
        val ages = queue.associate { it.id to (start - it.createdAt) / 60_000L }
        assertEquals(mapOf("demo-intake-urgent" to 12L, "demo-intake-priority" to 40L, "demo-intake-standard" to 180L), ages)
    }

    @Test fun queueSortsByTierThenOldestFirst() = runTest {
        val repo = repo()
        clock = start + 1_000
        val newerUrgent = repo.submit(mapOf(2 to Answer.YES), result(Tier.URGENT), noContact)
        clock = start + 2_000
        val newestStandard = repo.submit(emptyMap(), result(Tier.STANDARD), noContact)

        val ids = repo.observeQueue().first().map { it.id }
        assertEquals(
            listOf("demo-intake-urgent", newerUrgent.id, "demo-intake-priority", "demo-intake-standard", newestStandard.id),
            ids
        )
    }

    @Test fun submitSetsCreatedAtAndAppearsInQueue() = runTest {
        val repo = repo()
        clock = start + 5_000
        val saved = repo.submit(mapOf(1 to Answer.NO), result(Tier.STANDARD), noContact)
        assertEquals(start + 5_000, saved.createdAt)
        assertEquals(saved, repo.observeQueue().first().first { it.id == saved.id })
    }

    @Test fun updateSafeContactChangesOnlyContact() = runTest {
        val repo = repo()
        val updated = repo.updateSafeContact("demo-intake-standard", SafeContact(SafeContact.Mode.CODE_WORD, codeWord = "green"))
        assertEquals("green", updated?.safeContact?.codeWord)
        assertEquals(updated, repo.observeQueue().first().first { it.id == "demo-intake-standard" })
    }

    @Test fun claimAndSetStatus() = runTest {
        val repo = repo()
        val claimed = repo.claim("demo-intake-standard", "fictional-worker")
        assertEquals("fictional-worker", claimed?.claimedBy)
        assertEquals(IntakeStatus.CLAIMED, claimed?.status)
        assertEquals(IntakeStatus.CONTACTED, repo.setStatus("demo-intake-standard", IntakeStatus.CONTACTED)?.status)
    }

    @Test fun raiseTierNeverLowers() = runTest {
        val repo = repo()
        assertEquals(Tier.URGENT, repo.raiseTier("demo-intake-urgent", Tier.STANDARD)?.ruleResult?.tier)
        assertEquals(Tier.URGENT, repo.raiseTier("demo-intake-urgent", Tier.PRIORITY)?.ruleResult?.tier)
        assertEquals(Tier.PRIORITY, repo.raiseTier("demo-intake-priority", Tier.STANDARD)?.ruleResult?.tier)
        val urgent = repo.observeQueue().first().first { it.id == "demo-intake-urgent" }
        assertEquals(Tier.URGENT, urgent.ruleResult.tier)
    }

    @Test fun raiseTierMovesUpAndResorts() = runTest {
        val repo = repo()
        assertEquals(Tier.URGENT, repo.raiseTier("demo-intake-standard", Tier.URGENT)?.ruleResult?.tier)
        val ids = repo.observeQueue().first().map { it.id }
        assertEquals(listOf("demo-intake-standard", "demo-intake-urgent", "demo-intake-priority"), ids)
    }

    @Test fun unknownIntakeOperationsReturnNull() = runTest {
        val repo = repo()
        assertNull(repo.updateSafeContact("missing", noContact))
        assertNull(repo.claim("missing", "worker"))
        assertNull(repo.setStatus("missing", IntakeStatus.CLOSED))
        assertNull(repo.raiseTier("missing", Tier.PRIORITY))
        assertEquals(3, repo.observeQueue().first().size)
    }
}
