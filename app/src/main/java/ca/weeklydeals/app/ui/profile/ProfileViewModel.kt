package ca.weeklydeals.app.ui.profile

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import ca.weeklydeals.app.data.remote.ProfileSharing
import ca.weeklydeals.app.data.remote.SharedProfile
import ca.weeklydeals.app.data.repository.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class ProfileUiState(
    val profile: ProfileEntity = ProfileEntity(),
    val role: Role? = null,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val shared: List<SharedProfile> = emptyList(),
    val message: UiText? = null,
    val error: UiText? = null,
    val pendingPublish: Boolean = false,
)

class ProfileViewModel(
    private val repository: ProfileRepository,
    private val sharing: ProfileSharing?,
    private val currentRole: suspend () -> Role?,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProfileUiState())
    val state = mutableState.asStateFlow()

    init { reload() }

    fun reload() {
        if (state.value.busy) return
        viewModelScope.launch {
            mutableState.update { it.copy(busy = true, error = null, shared = emptyList()) }
            try {
                val savedProfile = repository.get()
                val profile = savedProfile ?: ProfileEntity()
                mutableState.update { it.copy(profile = profile) }
                val role = withTimeout(15_000) { currentRole() }
                mutableState.update { it.copy(role = role, profile = profile) }
                if (role == Role.SURVIVOR && savedProfile != null) publish(profile)
                if (role == Role.TRUSTED) {
                    // Clear any previous result first so a failed refresh cannot show revoked data.
                    mutableState.update { it.copy(shared = emptyList()) }
                    val shared = withTimeout(15_000) { requireNotNull(sharing).loadShared() }
                    mutableState.update { it.copy(shared = shared) }
                }
            } catch (error: CancellationException) {
                if (error is kotlinx.coroutines.TimeoutCancellationException) {
                    mutableState.update { it.copy(error = UiText.Resource(R.string.hidden_profile_request_timed_out_try_again_when_e9b9)) }
                } else throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(error = UiText.Resource(R.string.hidden_could_not_load_profiles_check_your_connection_7eaf)) }
            } finally {
                mutableState.update { it.copy(loading = false, busy = false) }
            }
        }
    }

    fun save(profile: ProfileEntity) {
        if (state.value.busy || state.value.role == Role.TRUSTED || state.value.role == Role.ADMIN) return
        viewModelScope.launch {
            mutableState.update { it.copy(busy = true, message = null, error = null) }
            try {
                val saved = repository.update(profile.situationSummary, profile.documentsToGather,
                    profile.medicalInfo, profile.sharedFields, emergencyAddress = profile.emergencyAddress)
                mutableState.update { it.copy(profile = saved, pendingPublish = true, message = UiText.Resource(R.string.hidden_saved_on_this_device_eca2)) }
                publish(saved)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(error = UiText.Resource(R.string.hidden_profile_could_not_be_saved_each_field_6517)) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    fun retryPublish() {
        if (state.value.busy) return
        viewModelScope.launch {
            mutableState.update { it.copy(busy = true) }
            try { publish(repository.get() ?: ProfileEntity()) }
            finally { mutableState.update { it.copy(busy = false) } }
        }
    }

    private suspend fun publish(profile: ProfileEntity) {
        try {
            withTimeout(15_000) {
                check(currentRole() == Role.SURVIVOR)
                requireNotNull(sharing).publish(repository.sharedProjection(profile))
            }
            mutableState.update { it.copy(pendingPublish = false, error = null,
                message = UiText.Resource(R.string.hidden_saved_only_selected_fields_are_available_to_1423)) }
        } catch (error: CancellationException) {
            if (error !is kotlinx.coroutines.TimeoutCancellationException) throw error
            publishFailed()
        } catch (_: Exception) { publishFailed() }
    }

    private fun publishFailed() {
        mutableState.update { it.copy(pendingPublish = true,
            error = UiText.Resource(R.string.hidden_saved_locally_sharing_has_not_updated_previously_1457)) }
    }
}
