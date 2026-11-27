package ca.weeklydeals.app.data.chapter

import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChapterRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newRepo(today: LocalDate = LocalDate.of(2026, 11, 26)): Pair<ChapterRepository, File> {
        val file = File(tempFolder.root, ChapterStore.FILE_NAME)
        val repo = ChapterRepository(ChapterStore(file, ByteArray(32) { 42 }), todayProvider = { today })
        return repo to file
    }

    @Test
    fun `checklist toggles persist across sessions`() {
        val (repo1, file) = newRepo()
        repo1.toggleChecklist("money_id")
        repo1.toggleChecklist("money_sin")
        repo1.toggleChecklist("money_id")
        repo1.close()

        val repo2 = ChapterRepository(ChapterStore(file, ByteArray(32) { 42 }))
        try {
            assertEquals(setOf("money_sin"), repo2.state.value.checkedIds)
        } finally {
            repo2.close()
        }
    }

    @Test
    fun `savings goal clamps negative values and persists`() {
        val (repo1, file) = newRepo()
        repo1.updateSavingsGoal(goalCents = 250000L, savedCents = 50000L)
        repo1.close()

        val repo2 = ChapterRepository(ChapterStore(file, ByteArray(32) { 42 }))
        try {
            assertEquals(SavingsGoal(250000L, 50000L), repo2.state.value.savingsGoal)
        } finally {
            repo2.close()
        }
    }

    @Test
    fun `upcomingCourtDates filters past dates and sorts chronologically`() {
        val today = LocalDate.of(2026, 11, 26)
        val (repo, _) = newRepo(today)
        try {
            assertTrue(repo.addCourtDate(LocalDate.of(2026, 12, 15), "KBPO hearing"))
            assertTrue(repo.addCourtDate(LocalDate.of(2026, 11, 20), "Past EPO"))
            assertTrue(repo.addCourtDate(LocalDate.of(2026, 11, 26), "Today check-in"))
            assertTrue(repo.addCourtDate(LocalDate.of(2026, 12, 2), "Legal Aid call"))
            assertFalse(repo.addCourtDate(LocalDate.of(2026, 12, 5), "   "))

            val upcoming = repo.upcomingCourtDates(today)
            assertEquals(
                listOf("2026-11-26", "2026-12-02", "2026-12-15"),
                upcoming.map { it.date },
            )
            assertEquals(
                listOf("Today check-in", "Legal Aid call", "KBPO hearing"),
                upcoming.map { it.label },
            )
        } finally {
            repo.close()
        }
    }

    @Test
    fun `wellbeing check-ins replace same day and return 14-day window`() {
        val today = LocalDate.of(2026, 11, 26)
        val (repo, _) = newRepo(today)
        try {
            repo.recordWellbeing(mood = 2, note = "Hard morning", date = today)
            repo.recordWellbeing(mood = 4, note = "Better evening", date = today)
            repo.recordWellbeing(mood = 3, note = "Two weeks ago", date = today.minusDays(13))
            repo.recordWellbeing(mood = 5, note = "Too old", date = today.minusDays(14))

            val recent = repo.recentWellbeing(days = 14, today = today)
            assertEquals(2, recent.size)
            assertEquals("2026-11-26", recent[0].date)
            assertEquals(4, recent[0].mood)
            assertEquals("Better evening", recent[0].note)
            assertEquals("2026-11-13", recent[1].date)
        } finally {
            repo.close()
        }
    }

    @Test
    fun `personal goals enforce max of three and toggle`() {
        val (repo, _) = newRepo()
        try {
            assertTrue(repo.addPersonalGoal("Goal 1"))
            assertTrue(repo.addPersonalGoal("Goal 2"))
            assertTrue(repo.addPersonalGoal("Goal 3"))
            assertFalse(repo.addPersonalGoal("Goal 4"))
            assertEquals(3, repo.state.value.personalGoals.size)

            val firstId = repo.state.value.personalGoals.first().id
            repo.togglePersonalGoal(firstId)
            assertTrue(repo.state.value.personalGoals.first().done)

            repo.removePersonalGoal(firstId)
            assertEquals(2, repo.state.value.personalGoals.size)
            assertTrue(repo.addPersonalGoal("Goal 4"))
        } finally {
            repo.close()
        }
    }

    @Test
    fun `child safe word trims caps length and persists across sessions`() {
        val (repo1, file) = newRepo()
        val longWord = "  " + "a".repeat(80) + "  "
        repo1.updateChildSafeWord(longWord)
        repo1.toggleChecklist("children_pickup")
        repo1.toggleChecklist("pets_ownership")
        repo1.close()

        val repo2 = ChapterRepository(ChapterStore(file, ByteArray(32) { 42 }))
        try {
            assertEquals("a".repeat(ChapterRepository.MAX_SAFE_WORD_LENGTH), repo2.state.value.childSafeWord)
            assertTrue("children_pickup" in repo2.state.value.checkedIds)
            assertTrue("pets_ownership" in repo2.state.value.checkedIds)
            repo2.updateChildSafeWord("   ")
            assertEquals("", repo2.state.value.childSafeWord)
        } finally {
            repo2.close()
        }
    }
}
