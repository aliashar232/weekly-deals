package ca.weeklydeals.app.data.chapter

import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Unlocked-only repository for Next Chapter state, backed by [ChapterStore].
 * All mutations persist immediately to the encrypted file.
 */
class ChapterRepository(
    private val store: ChapterStore,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) {
    private val _state = MutableStateFlow(runCatching { store.read() }.getOrElse { ChapterState() })
    val state: StateFlow<ChapterState> = _state.asStateFlow()

    fun toggleChecklist(id: String) {
        update { current ->
            val next = if (id in current.checkedIds) current.checkedIds - id else current.checkedIds + id
            current.copy(checkedIds = next)
        }
    }

    fun updateSavingsGoal(goalCents: Long, savedCents: Long) {
        update { current ->
            current.copy(
                savingsGoal = SavingsGoal(
                    goalCents = goalCents.coerceAtLeast(0L),
                    savedCents = savedCents.coerceAtLeast(0L),
                ),
            )
        }
    }

    fun addCourtDate(date: LocalDate, label: String): Boolean {
        val clean = label.trim()
        if (clean.isEmpty()) return false
        val item = CourtDateItem(
            id = UUID.randomUUID().toString(),
            date = date.toString(),
            label = clean.take(MAX_LABEL_LENGTH),
        )
        update { current ->
            val merged = (current.courtDates + item).sortedBy { it.date }
            current.copy(courtDates = merged)
        }
        return true
    }

    fun removeCourtDate(id: String) {
        update { current ->
            current.copy(courtDates = current.courtDates.filterNot { it.id == id })
        }
    }

    /**
     * Upcoming court dates on or after [today], sorted chronologically.
     * Exposed for in-app display and future disguised reminder scheduling.
     */
    fun upcomingCourtDates(today: LocalDate = todayProvider()): List<CourtDateItem> =
        _state.value.courtDates
            .mapNotNull { item -> item.parsedDate()?.let { parsed -> parsed to item } }
            .filter { (parsed, _) -> !parsed.isBefore(today) }
            .sortedBy { (parsed, _) -> parsed }
            .map { (_, item) -> item }

    fun recordWellbeing(mood: Int, note: String = "", date: LocalDate = todayProvider()) {
        val clampedMood = mood.coerceIn(1, 5)
        val dateKey = date.toString()
        val entry = WellbeingCheckIn(
            date = dateKey,
            mood = clampedMood,
            note = note.trim().take(MAX_WELLBEING_NOTE_LENGTH),
        )
        update { current ->
            val filtered = current.wellbeing.filterNot { it.date == dateKey }
            val combined = (filtered + entry).sortedByDescending { it.date }.take(MAX_WELLBEING_DAYS)
            current.copy(wellbeing = combined)
        }
    }

    fun recentWellbeing(days: Int = 14, today: LocalDate = todayProvider()): List<WellbeingCheckIn> {
        val cutoff = today.minusDays((days - 1).coerceAtLeast(0).toLong())
        return _state.value.wellbeing
            .mapNotNull { entry -> entry.parsedDate()?.let { d -> d to entry } }
            .filter { (d, _) -> !d.isBefore(cutoff) && !d.isAfter(today) }
            .sortedByDescending { (d, _) -> d }
            .map { (_, entry) -> entry }
    }

    fun addPersonalGoal(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        if (_state.value.personalGoals.size >= MAX_PERSONAL_GOALS) return false
        val goal = PersonalGoal(
            id = UUID.randomUUID().toString(),
            text = clean.take(MAX_LABEL_LENGTH),
            done = false,
        )
        update { current ->
            if (current.personalGoals.size >= MAX_PERSONAL_GOALS) current
            else current.copy(personalGoals = current.personalGoals + goal)
        }
        return true
    }

    fun togglePersonalGoal(id: String) {
        update { current ->
            current.copy(
                personalGoals = current.personalGoals.map { goal ->
                    if (goal.id == id) goal.copy(done = !goal.done) else goal
                },
            )
        }
    }

    fun removePersonalGoal(id: String) {
        update { current ->
            current.copy(personalGoals = current.personalGoals.filterNot { it.id == id })
        }
    }

    fun updateChildSafeWord(safeWord: String) {
        val clean = safeWord.trim().take(MAX_SAFE_WORD_LENGTH)
        update { current ->
            current.copy(childSafeWord = clean)
        }
    }

    fun close() {
        store.close()
    }

    private fun update(transform: (ChapterState) -> ChapterState) {
        val next = transform(_state.value)
        store.write(next)
        _state.value = next
    }

    private fun WellbeingCheckIn.parsedDate(): LocalDate? = runCatching { LocalDate.parse(date) }.getOrNull()

    companion object {
        const val MAX_PERSONAL_GOALS = 3
        const val MAX_WELLBEING_DAYS = 90
        const val MAX_LABEL_LENGTH = 120
        const val MAX_WELLBEING_NOTE_LENGTH = 160
        const val MAX_SAFE_WORD_LENGTH = 60
    }
}
