package ca.weeklydeals.app.ui.resources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.data.repository.ResourceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class ResourcesUiState(
    val resources: List<ResourceEntity> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val loadError: String? = null,
    val refreshMessage: String? = null,
)

class ResourcesViewModel(private val repository: ResourceRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(ResourcesUiState())
    val state = mutableState.asStateFlow()
    private var observation: Job? = null

    init {
        retry()
        refresh()
    }

    fun retry() {
        observation?.cancel()
        observation = viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true, loadError = null) }
            try {
                repository.seedDefaults()
                repository.observeAll().collect { resources ->
                    mutableState.update { it.copy(resources = resources, isLoading = false, loadError = null) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(isLoading = false, loadError = "Could not load saved services. Try again.") }
            }
        }
    }

    fun refresh() {
        if (state.value.isRefreshing) return
        mutableState.update { it.copy(isRefreshing = true, refreshMessage = null) }
        viewModelScope.launch {
            try {
                val updated = withTimeout(15_000) { repository.refreshDefaults() }
                mutableState.update {
                    it.copy(isRefreshing = false, refreshMessage =
                        if (updated) "Directory updated. Services are saved for offline use."
                        else "No directory updates available. Showing saved services.")
                }
            } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
                mutableState.update {
                    it.copy(isRefreshing = false, refreshMessage = "Refresh timed out. Saved services are still available.")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update {
                    it.copy(isRefreshing = false, refreshMessage = "Could not refresh. Check your connection and sign-in, then try again. Saved services remain available.")
                }
            }
        }
    }
}