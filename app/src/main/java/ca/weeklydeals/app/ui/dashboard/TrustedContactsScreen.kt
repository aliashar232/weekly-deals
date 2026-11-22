package ca.weeklydeals.app.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.local.entity.SafeToStay
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsChip
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

/** Connection state for UI rendering. A contact is paired when the backend supplies its uid. */
data class TrustedContactUiModel(
    val id: String,
    val name: String,
    val phoneE164: String,
    val relationship: String,
    val email: String? = null,
    /** Local-only note; never include this field in a backend request. */
    val privateNote: String = "",
    val safeToStay: SafeToStay = SafeToStay.UNKNOWN,
    val sosRecipient: Boolean = false,
    val priority: Int = 0,
    val paired: Boolean = false,
)

data class TrustedContactsUiState(
    val contacts: List<TrustedContactUiModel> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: UiText? = null,
    val isPairingBusy: Boolean = false,
    val pairingMessage: UiText? = null,
    val pairingErrorMessage: UiText? = null,
    val inviteCode: String? = null,
    val isSaving: Boolean = false,
    val saveRevision: Int = 0,
)

/** Data collected by the add/edit form. Phone, email, and privateNote are local contact data. */
data class TrustedContactDraft(
    val name: String,
    val phoneE164: String,
    val relationship: String,
    val email: String,
    val privateNote: String,
    val safeToStay: SafeToStay,
    val sosRecipient: Boolean,
)

@Composable
fun TrustedContactsScreen(
    state: TrustedContactsUiState,
    pairingAvailable: Boolean,
    onRetry: () -> Unit,
    /** Called with null id for add, or the existing id for edit; persist these fields locally. */
    onSaveContact: (id: String?, draft: TrustedContactDraft) -> Unit,
    onRemoveContact: (id: String) -> Unit,
    onSetSosRecipient: (id: String, selected: Boolean) -> Unit,
    /** Only the contact id should be sent to the pairing service; never send local contact fields. */
    onInviteContact: (id: String) -> Unit,
    onAcceptInvite: (code: String) -> Unit = {},
    onRefreshPairings: () -> Unit = {},
    /**
     * Move [id] up (towards priority 0) or down when [up] is true/false. Called when the user
     * taps the reorder buttons (backlog #45).  Defaults to a no-op so existing callers and
     * preview functions compile without changes.
     */
    onMoveContact: (id: String, up: Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    /** The survivor's last-seen sharing switch (#31.3), shown just below the pairing panel. */
    lastSeenSharingCard: (@Composable () -> Unit)? = null,
    onQuickExit: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<TrustedContactUiModel?>(null) }
    var showAddForm by remember { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<TrustedContactUiModel?>(null) }
    val formContact = editing
    LaunchedEffect(state.saveRevision) {
        if (state.saveRevision > 0) { showAddForm = false; editing = null }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            stringResource(R.string.hjc_contacts_intro),
            color = DealsMuted,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(14.dp))
        PrivateDataNotice()
        ca.weeklydeals.app.ui.entries.SharingTools(onQuickExit)
        Spacer(Modifier.height(12.dp))
        InviteCodePanel(
            state = state,
            pairingAvailable = pairingAvailable,
            onAcceptInvite = onAcceptInvite,
            onRefreshPairings = onRefreshPairings,
        )
        if (lastSeenSharingCard != null) {
            Spacer(Modifier.height(12.dp))
            lastSeenSharingCard()
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(stringResource(R.string.hjc_your_contacts), color = DealsText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    pluralStringResource(R.plurals.hjc_contact_count, state.contacts.size, state.contacts.size),
                    color = DealsMuted,
                    fontSize = 12.sp,
                )
            }
            Button(
                onClick = { showAddForm = true },
                modifier = Modifier.testTag("trustedContactAdd"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) {
                Text(stringResource(R.string.hjc_add_contact))
            }
        }
        Spacer(Modifier.height(12.dp))
        state.errorMessage?.let { Text(it.asString(), color = DealsDanger) }
        when {
            state.isLoading -> TrustedContactsLoading()
            state.errorMessage != null && state.contacts.isEmpty() && !showAddForm -> TrustedContactsError(state.errorMessage, onRetry)
            state.contacts.isEmpty() -> TrustedContactsEmpty(onAdd = { showAddForm = true })
            else -> {
                val sorted = state.contacts.sortedWith(compareBy(TrustedContactUiModel::priority, TrustedContactUiModel::name))
                sorted.forEachIndexed { index, contact ->
                    TrustedContactCard(
                        contact = contact,
                        pairingAvailable = pairingAvailable,
                        pairingBusy = state.isPairingBusy,
                        position = index + 1,
                        total = sorted.size,
                        onEdit = { editing = contact },
                        onRemove = { pendingRemoval = contact },
                        onSetSosRecipient = { selected -> onSetSosRecipient(contact.id, selected) },
                        onInvite = { onInviteContact(contact.id) },
                        onMoveUp = { onMoveContact(contact.id, true) },
                        onMoveDown = { onMoveContact(contact.id, false) },
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showAddForm || formContact != null) {
        val initialDraft = remember(formContact?.id) {
            formContact?.toDraft() ?: TrustedContactDraft(
                name = "",
                phoneE164 = "",
                relationship = "",
                email = "",
                privateNote = "",
                safeToStay = SafeToStay.UNKNOWN,
                sosRecipient = false,
            )
        }
        TrustedContactFormDialog(
            title = if (formContact == null) stringResource(R.string.hjc_add_trusted) else stringResource(R.string.hjc_edit_trusted),
            initialDraft = initialDraft,
            saving = state.isSaving,
            error = state.errorMessage,
            onDismiss = { showAddForm = false; editing = null },
            onSave = { draft ->
                onSaveContact(formContact?.id, draft)
            },
        )
    }

    pendingRemoval?.let { contact ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(stringResource(R.string.hjc_remove_named, contact.name)) },
            text = { Text(stringResource(R.string.hjc_remove_description)) },
            confirmButton = {
                TextButton(
                    onClick = { onRemoveContact(contact.id); pendingRemoval = null },
                    modifier = Modifier.testTag("confirmRemoveTrustedContact"),
                ) { Text(stringResource(R.string.hjc_remove), color = DealsDanger) }
            },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text(stringResource(R.string.hjc_cancel)) } },
        )
    }
}

@Composable
private fun PrivateDataNotice() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = DealsSoftGreen,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Text(
            stringResource(R.string.hjc_contacts_privacy),
            modifier = Modifier.padding(12.dp),
            color = DealsGreen,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun InviteCodePanel(
    state: TrustedContactsUiState,
    pairingAvailable: Boolean,
    onAcceptInvite: (String) -> Unit,
    onRefreshPairings: () -> Unit,
) {
    var code by remember { mutableStateOf("") }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("trustedContactPairingPanel"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(R.string.hjc_connect_invite), color = DealsText, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.hjc_invite_intro),
                color = DealsMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = code,
                onValueChange = {
                    code = it.uppercase().filter { char -> char in "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" }.take(20)
                },
                modifier = Modifier.fillMaxWidth().testTag("trustedContactInviteCode"),
                label = { Text(stringResource(R.string.hjc_invite_code)) },
                placeholder = { Text(stringResource(R.string.hjc_invite_placeholder)) },
                singleLine = true,
                enabled = pairingAvailable && !state.isPairingBusy,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    onAcceptInvite(code.trim())
                    code = ""
                },
                enabled = pairingAvailable && code.length == 20 && !state.isPairingBusy,
                modifier = Modifier.fillMaxWidth().testTag("acceptTrustedContactInvite"),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) {
                if (state.isPairingBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.hjc_connect_account))
            }
            OutlinedButton(
                onClick = onRefreshPairings,
                enabled = pairingAvailable && !state.isPairingBusy,
                modifier = Modifier.fillMaxWidth().testTag("refreshTrustedContactPairings"),
            ) {
                Text(if (state.isPairingBusy) stringResource(R.string.hjc_refreshing) else stringResource(R.string.hjc_refresh_connections))
            }
            state.inviteCode?.let { invite ->
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.hjc_share_code), color = DealsMuted, fontSize = 12.sp)
                SelectionContainer {
                    Text(
                        invite,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).testTag("trustedContactInviteResult"),
                        color = DealsGreen,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                }
                Text(stringResource(R.string.hjc_code_expiry), color = DealsMuted, fontSize = 11.sp)
            }
            state.pairingMessage?.let {
                Spacer(Modifier.height(8.dp))
                Text(it.asString(), modifier = Modifier.testTag("pairingSuccess"), color = DealsGreen, fontSize = 12.sp)
            }
            state.pairingErrorMessage?.let {
                Spacer(Modifier.height(8.dp))
                Text(it.asString(), modifier = Modifier.testTag("pairingError"), color = DealsDanger, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TrustedContactsLoading() {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).testTag("trustedContactsLoading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.hjc_contacts_loading), color = DealsMuted)
    }
}

@Composable
private fun TrustedContactsError(message: UiText, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.hjc_contacts_load_title), color = DealsText, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(message.asString(), color = DealsMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry, modifier = Modifier.testTag("trustedContactsRetry")) {
            Text(stringResource(R.string.hjc_retry))
        }
    }
}

@Composable
private fun TrustedContactsEmpty(onAdd: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("trustedContactsEmpty"),
        shape = RoundedCornerShape(16.dp),
        color = DealsPanel,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.hjc_contacts_empty), color = DealsText, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.hjc_contacts_empty_description),
                color = DealsMuted,
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onAdd) { Text(stringResource(R.string.hjc_add_first_contact)) }
        }
    }
}

@Composable
private fun TrustedContactCard(
    contact: TrustedContactUiModel,
    pairingAvailable: Boolean,
    pairingBusy: Boolean,
    position: Int = 1,
    total: Int = 1,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onSetSosRecipient: (Boolean) -> Unit,
    onInvite: () -> Unit,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
) {
    val sosDescription = stringResource(R.string.hjc_include_named_sos, contact.name)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("trustedContact_${contact.id}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val initials = contact.name.trim().split(Regex("\\s+")).take(2)
                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
                Surface(shape = CircleShape, color = DealsSoftGreen, modifier = Modifier.size(44.dp)) {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Text(initials.ifBlank { "?" }, color = DealsGreen, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(contact.name, color = DealsText, fontWeight = FontWeight.SemiBold)
                    Text(contact.relationship, color = DealsMuted, fontSize = 12.sp)
                    Text("Priority $position", color = DealsMuted, fontSize = 11.sp,
                        modifier = Modifier.testTag("contactPriority_${contact.id}"))
                }
                ContactStatusChip(
                    label = if (contact.paired) stringResource(R.string.hjc_paired) else stringResource(R.string.hjc_not_paired),
                    connected = contact.paired,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(contact.phoneE164, color = DealsText, fontSize = 14.sp)
            contact.email?.takeIf(String::isNotBlank)?.let {
                Text(it, color = DealsMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (contact.safeToStay == SafeToStay.YES) {
                SafeToStayBadge()
            } else {
                Text(stringResource(R.string.hjc_can_offer_stay, contact.safeToStay.toLabel()),
                    color = DealsMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.hjc_include_sos), color = DealsText, fontSize = 13.sp)
                    Text(stringResource(R.string.hjc_device_saved), color = DealsMuted, fontSize = 11.sp)
                }
                Switch(
                    checked = contact.sosRecipient,
                    onCheckedChange = onSetSosRecipient,
                    modifier = Modifier.semantics {
                        contentDescription = sosDescription
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f).testTag("editTrustedContact_${contact.id}")) { Text(stringResource(R.string.hjc_edit)) }
                if (!contact.paired) {
                    OutlinedButton(
                        onClick = onInvite,
                        enabled = pairingAvailable && !pairingBusy,
                        modifier = Modifier.weight(1f).testTag("inviteTrustedContact_${contact.id}"),
                    ) { Text(if (pairingAvailable) stringResource(R.string.hjc_create_invite) else stringResource(R.string.hjc_invite_later)) }
                }
                TextButton(onClick = onRemove, modifier = Modifier.testTag("removeTrustedContact_${contact.id}")) {
                    Text(stringResource(R.string.hjc_remove), color = DealsDanger)
                }
            }
            // Move up / Move down — only shown when there are 2+ contacts (backlog #45).
            if (total >= 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onMoveUp,
                        enabled = position > 1,
                        modifier = Modifier.weight(1f).testTag("moveContactUp_${contact.id}"),
                    ) {
                        Text(
                            "↑ Move up",
                            modifier = Modifier.semantics { contentDescription = "Move ${contact.name} up" },
                        )
                    }
                    OutlinedButton(
                        onClick = onMoveDown,
                        enabled = position < total,
                        modifier = Modifier.weight(1f).testTag("moveContactDown_${contact.id}"),
                    ) {
                        Text(
                            "↓ Move down",
                            modifier = Modifier.semantics { contentDescription = "Move ${contact.name} down" },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactStatusChip(label: String, connected: Boolean) {
    Surface(shape = CircleShape, color = if (connected) DealsSoftGreen else DealsChip) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            color = if (connected) DealsGreen else DealsMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TrustedContactFormDialog(
    title: String,
    initialDraft: TrustedContactDraft,
    saving: Boolean,
    error: UiText?,
    onDismiss: () -> Unit,
    onSave: (TrustedContactDraft) -> Unit,
) {
    var name by remember(initialDraft) { mutableStateOf(initialDraft.name) }
    var phone by remember(initialDraft) { mutableStateOf(initialDraft.phoneE164) }
    var relationship by remember(initialDraft) { mutableStateOf(initialDraft.relationship) }
    var email by remember(initialDraft) { mutableStateOf(initialDraft.email) }
    var privateNote by remember(initialDraft) { mutableStateOf(initialDraft.privateNote) }
    var safeToStay by remember(initialDraft) { mutableStateOf(initialDraft.safeToStay) }
    var sosRecipient by remember(initialDraft) { mutableStateOf(initialDraft.sosRecipient) }
    var showErrors by remember { mutableStateOf(false) }
    val phoneValid = ContactRepository.validPhone(phone)
    val emailValid = ContactRepository.validEmail(email)
    val formValid = name.isNotBlank() && relationship.isNotBlank() && phoneValid && emailValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                error?.let { Text(it.asString(), color = DealsDanger) }
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.hjc_name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("trustedContactName"))
                OutlinedTextField(
                    phone,
                    { phone = it },
                    label = { Text(stringResource(R.string.hjc_phone)) },
                    supportingText = { Text(if (showErrors && !phoneValid) stringResource(R.string.hjc_phone_invalid) else stringResource(R.string.hjc_phone_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("trustedContactPhone"),
                )
                OutlinedTextField(relationship, { relationship = it }, label = { Text(stringResource(R.string.hjc_relationship)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("trustedContactRelationship"))
                OutlinedTextField(email, { email = it }, label = { Text(stringResource(R.string.hjc_email_optional)) },
                    isError = showErrors && !emailValid,
                    supportingText = { if (showErrors && !emailValid) Text(stringResource(R.string.hjc_email_invalid)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("trustedContactEmail"))
                Text(stringResource(R.string.hjc_safe_stay_question), color = DealsText, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        SafeToStay.UNKNOWN to stringResource(R.string.hjc_not_sure),
                        SafeToStay.YES to stringResource(R.string.hjc_yes),
                        SafeToStay.NO to stringResource(R.string.hjc_no),
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = safeToStay == value,
                            onClick = { safeToStay = value },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
                OutlinedTextField(
                    privateNote,
                    { privateNote = it },
                    label = { Text(stringResource(R.string.hjc_private_note_local)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hjc_include_sos), modifier = Modifier.weight(1f), color = DealsText)
                    Switch(checked = sosRecipient, onCheckedChange = { sosRecipient = it })
                }
                if (showErrors && (name.isBlank() || relationship.isBlank())) {
                    Text(stringResource(R.string.hjc_contact_required), color = DealsDanger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    showErrors = true
                    if (formValid) {
                        onSave(
                            TrustedContactDraft(
                                name = name.trim(),
                                phoneE164 = phone.trim(),
                                relationship = relationship.trim(),
                                email = email.trim(),
                                privateNote = privateNote.trim(),
                                safeToStay = safeToStay,
                                sosRecipient = sosRecipient,
                            ),
                        )
                    }
                },
                modifier = Modifier.testTag("saveTrustedContact"),
                enabled = !saving,
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
            ) { Text(stringResource(R.string.hjc_save_contact)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.hjc_cancel)) } },
    )
}

private fun TrustedContactUiModel.toDraft() = TrustedContactDraft(
    name = name,
    phoneE164 = phoneE164,
    relationship = relationship,
    email = email.orEmpty(),
    privateNote = privateNote,
    safeToStay = safeToStay,
    sosRecipient = sosRecipient,
)

@Composable
private fun SafeToStay.toLabel() = when (this) {
    SafeToStay.YES -> stringResource(R.string.hjc_yes)
    SafeToStay.NO -> stringResource(R.string.hjc_no)
    SafeToStay.UNKNOWN -> stringResource(R.string.hjc_unspecified)
}

@Preview(showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedContactsEmptyPreview() {
    WeeklyDealsTheme {
        TrustedContactsScreen(
            state = TrustedContactsUiState(),
            pairingAvailable = false,
            onRetry = {},
            onSaveContact = { _, _ -> },
            onRemoveContact = {},
            onSetSosRecipient = { _, _ -> },
            onInviteContact = {},
            onAcceptInvite = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedContactsListPreview() {
    WeeklyDealsTheme {
        TrustedContactsScreen(
            state = TrustedContactsUiState(
                contacts = listOf(
                    TrustedContactUiModel(
                        id = "sample-contact",
                        name = "Morgan Lee",
                        phoneE164 = "+15555550123",
                        relationship = "Friend",
                        email = "morgan@example.test",
                        safeToStay = SafeToStay.UNKNOWN,
                        sosRecipient = true,
                    ),
                ),
            ),
            pairingAvailable = false,
            onRetry = {},
            onSaveContact = { _, _ -> },
            onRemoveContact = {},
            onSetSosRecipient = { _, _ -> },
            onInviteContact = {},
            onAcceptInvite = {},
        )
    }
}

@Preview(name = "Trusted contacts - loading", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedContactsLoadingPreview() {
    WeeklyDealsTheme {
        TrustedContactsScreen(
            state = TrustedContactsUiState(isLoading = true),
            pairingAvailable = false,
            onRetry = {},
            onSaveContact = { _, _ -> },
            onRemoveContact = {},
            onSetSosRecipient = { _, _ -> },
            onInviteContact = {},
            onAcceptInvite = {},
        )
    }
}

@Preview(name = "Trusted contacts - error", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedContactsErrorPreview() {
    WeeklyDealsTheme {
        TrustedContactsScreen(
            state = TrustedContactsUiState(errorMessage = UiText.Resource(R.string.hjc_retry)),
            pairingAvailable = false,
            onRetry = {},
            onSaveContact = { _, _ -> },
            onRemoveContact = {},
            onSetSosRecipient = { _, _ -> },
            onInviteContact = {},
            onAcceptInvite = {},
        )
    }
}
