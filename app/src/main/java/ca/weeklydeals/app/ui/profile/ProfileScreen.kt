package ca.weeklydeals.app.ui.profile

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import ca.weeklydeals.app.data.repository.ProfileRepository

val profileLabels = linkedMapOf(
    ProfileRepository.FIELD_SITUATION_SUMMARY to R.string.hidden_situation_summary_be35,
    ProfileRepository.FIELD_DOCUMENTS_TO_GATHER to R.string.hidden_documents_to_gather_fcac,
    ProfileRepository.FIELD_EMERGENCY_ADDRESS to R.string.emergency_address,
    ProfileRepository.FIELD_MEDICAL_INFO to R.string.hidden_medical_information_945b,
)

@Composable
fun ProfileScreen(state: ProfileUiState, onSave: (ProfileEntity) -> Unit,
    onReload: () -> Unit, onRetryPublish: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.loading) { CircularProgressIndicator(); return@Column }
        state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it.asString()) }
        if (state.role == Role.TRUSTED) {
            Text(stringResource(R.string.hidden_shared_profiles_0bb3), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.hidden_only_fields_shared_by_people_paired_with_9266))
            Button(onClick = onReload, enabled = !state.busy, modifier = Modifier.testTag("refreshSharedProfiles")) { Text(stringResource(R.string.hidden_refresh_shared_profiles_32ba)) }
            if (state.shared.isEmpty()) Text(stringResource(R.string.hidden_no_shared_profile_fields_available_3d38))
            state.shared.forEach { profile ->
                Card(Modifier.fillMaxWidth().testTag("sharedProfile-${profile.ownerUid}")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.hidden_paired_account, profile.ownerUid))
                        profileLabels.forEach { (key, label) ->
                            profile.fields[key]?.let { value -> Text(stringResource(label), style = MaterialTheme.typography.titleSmall); Text(value.ifBlank { stringResource(R.string.hidden_no_details_provided_d9fc) }) }
                        }
                    }
                }
            }
        } else if (state.role == Role.ADMIN) {
            Text(stringResource(R.string.hidden_private_profiles_are_available_only_to_their_e6c2))
        } else {
            Text(stringResource(R.string.hidden_your_information_dda1), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.hidden_your_details_stay_in_your_encrypted_vault_0a56))
            var draft by remember(state.profile) { mutableStateOf(state.profile) }
            profileLabels.forEach { (key, label) ->
                val value = when (key) {
                    ProfileRepository.FIELD_SITUATION_SUMMARY -> draft.situationSummary
                    ProfileRepository.FIELD_DOCUMENTS_TO_GATHER -> draft.documentsToGather
                    ProfileRepository.FIELD_EMERGENCY_ADDRESS -> draft.emergencyAddress
                    else -> draft.medicalInfo
                }
                OutlinedTextField(value, { text ->
                    draft = when (key) {
                        ProfileRepository.FIELD_SITUATION_SUMMARY -> draft.copy(situationSummary = text)
                        ProfileRepository.FIELD_DOCUMENTS_TO_GATHER -> draft.copy(documentsToGather = text)
                        ProfileRepository.FIELD_EMERGENCY_ADDRESS -> draft.copy(emergencyAddress = text)
                        else -> draft.copy(medicalInfo = text)
                    }
                }, label = { Text(stringResource(label)) }, minLines = 2, enabled = !state.busy,
                    isError = value.length > 4000, supportingText = { Text(stringResource(R.string.hidden_character_limit, value.length)) },
                    modifier = Modifier.fillMaxWidth().testTag("profile-$key"))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hidden_share_field, stringResource(label)), modifier = Modifier.weight(1f))
                    Switch(key in draft.sharedFields, { selected ->
                        draft = draft.copy(sharedFields = if (selected) draft.sharedFields + key else draft.sharedFields - key)
                    }, enabled = !state.busy, modifier = Modifier.testTag("share-$key"))
                }
            }
            Button(onClick = { onSave(draft) }, enabled = !state.busy &&
                listOf(draft.situationSummary, draft.documentsToGather, draft.medicalInfo, draft.emergencyAddress).all { it.length <= 4000 },
                modifier = Modifier.testTag("saveProfile")) { Text(stringResource(R.string.hidden_save_profile_f597)) }
            if (state.pendingPublish) OutlinedButton(onClick = onRetryPublish, enabled = !state.busy) { Text(stringResource(R.string.hidden_retry_sharing_saved_profile_43ea)) }
            if (state.role == null) OutlinedButton(onClick = onReload, enabled = !state.busy) { Text(stringResource(R.string.hidden_refresh_account_status_6165)) }
        }
    }
}
