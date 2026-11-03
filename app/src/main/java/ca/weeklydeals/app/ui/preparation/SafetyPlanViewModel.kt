package ca.weeklydeals.app.ui.preparation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanContactEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.repository.PreparationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SafetyPlanStep { WARNING_SIGNS, IN_THE_MOMENT, SAFE_PLACES, PEOPLE, SERVICES, SAFER, REASONS }

enum class SafetyPlanMessage { SAVE_FAILED, TOO_LONG, CONTACT_FAILED, EXPORTED, EXPORT_FAILED }

data class SafetyPlanState(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val plan: SafetyPlanEntity = SafetyPlanEntity(),
    val contacts: List<SafetyPlanContactEntity> = emptyList(),
    val trusted: List<ContactEntity> = emptyList(),
    val editing: Boolean = false,
    val message: SafetyPlanMessage? = null,
) {
    val stepIndex: Int get() = plan.lastStep.coerceIn(0, SafetyPlanStep.entries.lastIndex)
    val step: SafetyPlanStep get() = SafetyPlanStep.entries[stepIndex]
    val showPlan: Boolean get() = plan.completed && !editing
    val availableTrusted: List<ContactEntity>
        get() = trusted.filter { person -> contacts.none { it.phone == person.phoneE164 } }
}

/** Saves as the survivor types; the plan never leaves the encrypted store here (#52). */
class SafetyPlanViewModel(
    private val repository: PreparationRepository,
    trustedContacts: Flow<List<ContactEntity>> = flowOf(emptyList()),
) : ViewModel() {
    private val mutableState = MutableStateFlow(SafetyPlanState())
    val state: StateFlow<SafetyPlanState> = mutableState.asStateFlow()
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                // Read once: the draft on screen is newer than anything the database echoes back.
                val plan = repository.plan() ?: SafetyPlanEntity()
                mutableState.update { it.copy(plan = plan) }
                combine(repository.observePlanContacts(), trustedContacts) { contacts, trusted -> contacts to trusted }
                    .collect { (contacts, trusted) ->
                        mutableState.update { it.copy(contacts = contacts, trusted = trusted, loading = false) }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableState.update { it.copy(loading = false, loadFailed = true) }
            }
        }
    }

    fun edit(change: SafetyPlanEntity.() -> SafetyPlanEntity) {
        mutableState.update { it.copy(plan = it.plan.change(), message = null) }
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            persist()
        }
    }

    fun next() = moveWhenValid { copy(lastStep = (state.value.stepIndex + 1).coerceAtMost(SafetyPlanStep.entries.lastIndex)) }

    fun back() = moveWhenValid { copy(lastStep = (state.value.stepIndex - 1).coerceAtLeast(0)) }

    fun finish() {
        moveWhenValid { copy(completed = true) }
        mutableState.update { if (it.message == SafetyPlanMessage.TOO_LONG) it else it.copy(editing = false) }
    }

    fun startEditing(step: SafetyPlanStep = SafetyPlanStep.WARNING_SIGNS) {
        mutableState.update { it.copy(editing = true, plan = it.plan.copy(lastStep = step.ordinal)) }
        saveNow()
    }

    fun addContact(name: String, phone: String) = contactChange { repository.addPlanContact(name, phone) }

    fun removeContact(id: String) = contactChange { repository.removePlanContact(id) }

    fun contactFailed() = mutableState.update { it.copy(message = SafetyPlanMessage.CONTACT_FAILED) }

    fun exportFinished(saved: Boolean) = mutableState.update {
        it.copy(message = if (saved) SafetyPlanMessage.EXPORTED else SafetyPlanMessage.EXPORT_FAILED)
    }

    /** An answer over the limit stays on screen rather than being lost by moving on. */
    private fun moveWhenValid(change: SafetyPlanEntity.() -> SafetyPlanEntity) {
        if (PreparationRepository.tooLong(state.value.plan)) {
            mutableState.update { it.copy(message = SafetyPlanMessage.TOO_LONG) }
            return
        }
        mutableState.update { it.copy(plan = it.plan.change(), message = null) }
        saveNow()
    }

    private fun saveNow() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch { persist() }
    }

    private suspend fun persist() {
        try {
            repository.savePlan(state.value.plan)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            mutableState.update { it.copy(message = SafetyPlanMessage.TOO_LONG) }
        } catch (_: Exception) {
            // Also reached when Exit closes the database mid-save: the draft is simply not kept.
            mutableState.update { it.copy(message = SafetyPlanMessage.SAVE_FAILED) }
        }
    }

    private fun contactChange(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                contactFailed()
            }
        }
    }

    companion object {
        const val SAVE_DELAY_MS = 400L
    }
}
