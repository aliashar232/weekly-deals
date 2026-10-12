package ca.weeklydeals.app.ui.profile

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
    val message: String? = null,
    val error: String? = null,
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
                    mutableState.update { it.copy(error = "Profile request timed out. Try again when connected.") }
                } else throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(error = "Could not load profiles. Check your connection and try again.") }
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
                    profile.medicalInfo, profile.sharedFields)
                mutableState.update { it.copy(profile = saved, pendingPublish = true, message = "Saved on this device.") }
                publish(saved)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(error = "Profile could not be saved. Each field allows up to 4000 characters.") }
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
                message = "Saved. Only selected fields are available to paired trusted people.") }
        } catch (error: CancellationException) {
            if (error !is kotlinx.coroutines.TimeoutCancellationException) throw error
            publishFailed()
        } catch (_: Exception) { publishFailed() }
    }

    private fun publishFailed() {
        mutableState.update { it.copy(pendingPublish = true,
            error = "Saved locally; sharing has not updated. Previously shared fields remain visible until you retry successfully.") }
    }
}
