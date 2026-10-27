package ca.weeklydeals.app.ui.preparation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.MedicalInfoEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.repository.PreparationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PreparationState(
    val medical: MedicalInfoEntity = MedicalInfoEntity(),
    val plan: SafetyPlanEntity = SafetyPlanEntity(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
    val error: String? = null,
    val saved: Int = 0,
)

class PreparationViewModel(private val repository: PreparationRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(PreparationState())
    val state = mutableState.asStateFlow()
    init {
        viewModelScope.launch {
            try {
                combine(repository.observeMedical(), repository.observePlan()) { medical, plan ->
                    (medical ?: MedicalInfoEntity()) to (plan ?: SafetyPlanEntity())
                }.collect { (medical, plan) -> mutableState.update { it.copy(medical = medical, plan = plan, loading = false) } }
            } catch (e: CancellationException) { throw e
            } catch (_: Exception) { mutableState.update { it.copy(loading = false, loadFailed = true, error = "Could not open your encrypted information. Reopen this screen to retry.") } }
        }
    }
    fun saveMedical(value: MedicalInfoEntity) = save { repository.saveMedical(value) }
    fun savePlan(value: SafetyPlanEntity) = save { repository.savePlan(value) }
    private fun save(action: suspend () -> Unit) {
        if (state.value.busy || state.value.loading || state.value.loadFailed) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                action()
                mutableState.update { it.copy(busy = false, saved = it.saved + 1) }
            } catch (e: CancellationException) { throw e
            } catch (e: IllegalArgumentException) { mutableState.update { it.copy(busy = false, error = e.message) }
            } catch (_: Exception) { mutableState.update { it.copy(busy = false, error = "Changes could not be saved. Your draft is still here.") } }
        }
    }
}
