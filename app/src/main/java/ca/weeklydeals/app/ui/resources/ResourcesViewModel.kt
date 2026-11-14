package ca.weeklydeals.app.ui.resources

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.data.repository.ResourceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class ResourcesUiState(
    /** The survivor's own saved services (ResourceSource.USER). */
    val personal: List<ResourceEntity> = emptyList(),
    /** The bundled / refreshed default directory (ResourceSource.DEFAULT). */
    val directory: List<ResourceEntity> = emptyList(),
    /** Legacy accessor kept so existing callers that read all resources still compile. */
    val resources: List<ResourceEntity> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val loadError: UiText? = null,
    val refreshMessage: UiText? = null,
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
                combine(
                    repository.observePersonal(),
                    repository.observeDirectory(),
                ) { personal, directory -> personal to directory }
                    .collect { (personal, directory) ->
                        mutableState.update {
                            it.copy(
                                personal = personal,
                                directory = directory,
                                resources = personal + directory,
                                isLoading = false,
                                loadError = null,
                            )
                        }
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(isLoading = false, loadError = UiText.Resource(R.string.hidden_could_not_load_saved_services_try_again_c292)) }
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
                        if (updated) UiText.Resource(R.string.hidden_directory_updated_services_are_saved_for_offline_7d21)
                        else UiText.Resource(R.string.hidden_no_directory_updates_available_showing_saved_services_154f))
                }
            } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
                mutableState.update {
                    it.copy(isRefreshing = false, refreshMessage = UiText.Resource(R.string.hidden_refresh_timed_out_saved_services_are_still_a3e6))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update {
                    it.copy(isRefreshing = false, refreshMessage = UiText.Resource(R.string.hidden_could_not_refresh_check_your_connection_and_93c0))
                }
            }
        }
    }
}