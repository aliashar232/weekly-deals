package ca.weeklydeals.app.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.checkin.Intake
import ca.weeklydeals.app.data.checkin.IntakeRepository
import ca.weeklydeals.app.data.checkin.IntakeStatus
import ca.weeklydeals.app.data.checkin.Tier
import ca.weeklydeals.app.data.checkin.intakeQueueOrder
import ca.weeklydeals.app.ui.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class IntakeQueueUiState(
    val loading: Boolean = true,
    val loadError: Boolean = false,
    /** URGENT, then PRIORITY, then STANDARD; oldest first within a tier. */
    val intakes: List<Intake> = emptyList(),
    val selectedId: String? = null,
    val busy: Boolean = false,
    val message: UiText? = null,
    /** The queue shows fictional sample data until the real intake store is connected. */
    val sample: Boolean = false,
) {
    val selected: Intake? get() = intakes.firstOrNull { it.id == selectedId }
}

/**
 * WWF staff check-in queue (#128). Reads Saad's [IntakeRepository]; the tier comes from the
 * survivor's phone (SafetyRules) and staff may only raise it. Listening starts when the admin
 * dashboard opens and stops (with the data cleared) when it closes.
 */
class IntakeQueueViewModel(
    private val repository: IntakeRepository,
    private val staffId: String,
    private val sample: Boolean = false,
) : ViewModel() {
    private val mutableState = MutableStateFlow(IntakeQueueUiState(sample = sample))
    val state: StateFlow<IntakeQueueUiState> = mutableState.asStateFlow()
    private var observation: Job? = null

    fun start() {
        if (observation?.isActive == true) return
        mutableState.update { it.copy(loading = true, loadError = false) }
        observation = viewModelScope.launch {
            try {
                repository.observeQueue().collect { queue ->
                    mutableState.update { it.copy(loading = false, loadError = false, intakes = queue.sortedWith(intakeQueueOrder)) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(loading = false, loadError = true) }
            }
        }
    }

    /** Stops listening and forgets every intake, so nothing stays in memory after the dashboard closes. */
    fun stop() {
        observation?.cancel()
        observation = null
        mutableState.value = IntakeQueueUiState(sample = sample)
    }

    fun retry() {
        stop()
        start()
    }

    fun select(id: String?) = mutableState.update { it.copy(selectedId = id, message = null) }

    fun dismissMessage() = mutableState.update { it.copy(message = null) }

    fun claim(id: String) {
        if (find(id)?.status != IntakeStatus.NEW) return
        act { repository.claim(id, staffId) }
    }

    fun markContacted(id: String) {
        if (find(id)?.status != IntakeStatus.CLAIMED) return
        act { repository.setStatus(id, IntakeStatus.CONTACTED) }
    }

    fun close(id: String) {
        val status = find(id)?.status ?: return
        if (status == IntakeStatus.CLOSED) return
        act { repository.setStatus(id, IntakeStatus.CLOSED) }
    }

    /** Staff can raise a tier, never lower it; a lower or equal request never reaches the store. */
    fun raiseTier(id: String, requested: Tier) {
        val current = find(id)?.ruleResult?.tier ?: return
        if (requested <= current) {
            mutableState.update { it.copy(message = UiText.Resource(R.string.intake_tier_only_up)) }
            return
        }
        act { repository.raiseTier(id, requested) }
    }

    private fun find(id: String): Intake? = mutableState.value.intakes.firstOrNull { it.id == id }

    private fun act(block: suspend () -> Intake?) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val message = try {
                if (block() == null) UiText.Resource(R.string.intake_missing) else null
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                UiText.Resource(R.string.intake_action_failed)
            }
            mutableState.update { it.copy(busy = false, message = message) }
        }
    }

    override fun onCleared() = stop()

    companion object {
        const val OVERDUE_MS: Long = 2 * 60 * 60 * 1000L

        /** URGENT and nobody has claimed it for more than two hours. */
        fun isOverdue(intake: Intake, now: Long): Boolean =
            intake.ruleResult.tier == Tier.URGENT &&
                intake.status == IntakeStatus.NEW &&
                now - intake.createdAt > OVERDUE_MS

        /** The tiers a worker may raise to: only ones above the current tier. */
        fun higherTiers(current: Tier): List<Tier> = Tier.entries.filter { it > current }
    }
}
