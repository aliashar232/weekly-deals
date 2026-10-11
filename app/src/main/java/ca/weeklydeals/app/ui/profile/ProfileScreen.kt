package ca.weeklydeals.app.ui.profile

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
    ProfileRepository.FIELD_SITUATION_SUMMARY to "Situation summary",
    ProfileRepository.FIELD_DOCUMENTS_TO_GATHER to "Documents to gather",
    ProfileRepository.FIELD_MEDICAL_INFO to "Medical information",
)

@Composable
fun ProfileScreen(state: ProfileUiState, onSave: (ProfileEntity) -> Unit,
    onReload: () -> Unit, onRetryPublish: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.loading) { CircularProgressIndicator(); return@Column }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it) }
        if (state.role == Role.TRUSTED) {
            Text("Shared profiles", style = MaterialTheme.typography.titleLarge)
            Text("Only fields shared by people paired with your account appear here.")
            Button(onClick = onReload, enabled = !state.busy, modifier = Modifier.testTag("refreshSharedProfiles")) { Text("Refresh shared profiles") }
            if (state.shared.isEmpty()) Text("No shared profile fields available.")
            state.shared.forEach { profile ->
                Card(Modifier.fillMaxWidth().testTag("sharedProfile-${profile.ownerUid}")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Paired account: ${profile.ownerUid}")
                        profileLabels.forEach { (key, label) ->
                            profile.fields[key]?.let { value -> Text(label, style = MaterialTheme.typography.titleSmall); Text(value.ifBlank { "No details provided." }) }
                        }
                    }
                }
            }
        } else if (state.role == Role.ADMIN) {
            Text("Private profiles are available only to their owner and paired trusted people.")
        } else {
            Text("Your information", style = MaterialTheme.typography.titleLarge)
            Text("Your details stay in your encrypted vault. Share switches start off. Save to update sharing with paired trusted people.")
            var draft by remember(state.profile) { mutableStateOf(state.profile) }
            profileLabels.forEach { (key, label) ->
                val value = when (key) {
                    ProfileRepository.FIELD_SITUATION_SUMMARY -> draft.situationSummary
                    ProfileRepository.FIELD_DOCUMENTS_TO_GATHER -> draft.documentsToGather
                    else -> draft.medicalInfo
                }
                OutlinedTextField(value, { text ->
                    draft = when (key) {
                        ProfileRepository.FIELD_SITUATION_SUMMARY -> draft.copy(situationSummary = text)
                        ProfileRepository.FIELD_DOCUMENTS_TO_GATHER -> draft.copy(documentsToGather = text)
                        else -> draft.copy(medicalInfo = text)
                    }
                }, label = { Text(label) }, minLines = 2, enabled = !state.busy,
                    isError = value.length > 4000, supportingText = { Text("${value.length}/4000") },
                    modifier = Modifier.fillMaxWidth().testTag("profile-$key"))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Share $label", modifier = Modifier.weight(1f))
                    Switch(key in draft.sharedFields, { selected ->
                        draft = draft.copy(sharedFields = if (selected) draft.sharedFields + key else draft.sharedFields - key)
                    }, enabled = !state.busy, modifier = Modifier.testTag("share-$key"))
                }
            }
            Button(onClick = { onSave(draft) }, enabled = !state.busy &&
                listOf(draft.situationSummary, draft.documentsToGather, draft.medicalInfo).all { it.length <= 4000 },
                modifier = Modifier.testTag("saveProfile")) { Text("Save profile") }
            if (state.pendingPublish) OutlinedButton(onClick = onRetryPublish, enabled = !state.busy) { Text("Retry sharing saved profile") }
            if (state.role == null) OutlinedButton(onClick = onReload, enabled = !state.busy) { Text("Refresh account status") }
        }
    }
}
