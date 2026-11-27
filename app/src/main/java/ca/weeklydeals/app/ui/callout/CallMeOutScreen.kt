package ca.weeklydeals.app.ui.callout

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText

/**
 * "Need an excuse to leave?" (story 111): pick a trusted contact, edit a neutral text, and open the
 * system messages app with it filled in. The app itself sends nothing and uses no network.
 */
@Composable
fun CallMeOutRoute(
    getContactRepository: () -> ContactRepository?,
    onStartFakeCall: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val repository = getContactRepository()
    val contacts by (repository?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsState(initial = emptyList())
    CallMeOutScreen(contacts, onStartFakeCall, modifier)
}

@Composable
fun CallMeOutScreen(
    contacts: List<ContactEntity>,
    onStartFakeCall: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val defaultText = stringResource(R.string.callout_default_message)
    val ranked = CallMeOut.rankedContacts(contacts)
    var chosenId by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf(defaultText) }
    var noSmsApp by remember { mutableStateOf(false) }
    val notice = remember { SentMessageNoticeFlow() }
    var showNotice by remember { mutableStateOf(false) }
    if (showNotice) {
        SentMessageNoticeDialog(
            onContinue = { showNotice = false; notice.confirm() },
            onCancel = { showNotice = false; notice.cancel() },
        )
    }
    val chosen = CallMeOut.selectContact(contacts, chosenId)

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("callMeOut"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (chosen == null) {
            item {
                Text(
                    stringResource(if (ranked.isEmpty()) R.string.callout_no_contacts else R.string.callout_pick),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsText,
                )
            }
            items(ranked, key = { it.id }) { contact ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { chosenId = contact.id }.testTag("calloutContact"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.heightIn(min = 64.dp).padding(16.dp), verticalArrangement = Arrangement.Center) {
                        Text(contact.name, color = DealsText, style = MaterialTheme.typography.titleSmall)
                        if (contact.relationship.isNotBlank()) {
                            Text(contact.relationship, color = DealsMuted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } else {
            item {
                Text(stringResource(R.string.callout_to, chosen.name), style = MaterialTheme.typography.titleMedium, color = DealsText)
            }
            item {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(CallMeOut.MAX_MESSAGE_LENGTH) },
                    label = { Text(stringResource(R.string.callout_message_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("calloutMessage"),
                    minLines = 2,
                )
            }
            item { Text(stringResource(R.string.callout_send_note), color = DealsMuted, style = MaterialTheme.typography.bodySmall) }
            item {
                Button(
                    onClick = {
                        val uri = CallMeOut.smsUri(chosen.phoneE164) ?: return@Button
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(uri))
                            .putExtra("sms_body", CallMeOut.buildMessage(text, defaultText))
                        notice.request {
                            noSmsApp = try {
                                context.startActivity(intent)
                                false
                            } catch (e: ActivityNotFoundException) {
                                true
                            }
                        }
                        showNotice = true
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("calloutSend"),
                ) { Text(stringResource(R.string.callout_send)) }
            }
            if (noSmsApp) item { Text(stringResource(R.string.callout_no_sms), color = DealsDanger) }
            item {
                OutlinedButton(
                    onClick = { chosenId = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.callout_change_contact)) }
            }
        }
        if (onStartFakeCall != null) {
            item { Spacer(Modifier.height(8.dp)) }
            item {
                OutlinedButton(
                    onClick = onStartFakeCall,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("calloutFakeCall"),
                ) { Text(stringResource(R.string.callout_fake_call)) }
            }
        }
    }
}
