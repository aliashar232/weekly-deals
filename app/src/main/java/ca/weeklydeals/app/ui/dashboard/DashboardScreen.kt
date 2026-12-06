package ca.weeklydeals.app.ui.dashboard

import ca.weeklydeals.app.data.local.entity.ProfileEntity
import ca.weeklydeals.app.ui.profile.ProfileScreen
import ca.weeklydeals.app.ui.profile.ProfileUiState

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.resources.ResourcesScreen
import ca.weeklydeals.app.ui.resources.ResourcesUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import ca.weeklydeals.app.ui.components.QuickExitButton
import ca.weeklydeals.app.ui.settings.SurvivorSettingsScreen
import ca.weeklydeals.app.R
import androidx.compose.ui.res.stringResource

private enum class DashboardIcon {
    Contacts, Location, Map, Messages, Assistant, Documents, Notes, Resources, Support,
    Home, Updates, Settings,
}

private enum class DashboardTab(val labelRes: Int, val icon: DashboardIcon) {
    Home(R.string.nav_safety, DashboardIcon.Home),
    People(R.string.nav_people, DashboardIcon.Contacts),
    Records(R.string.nav_records, DashboardIcon.Documents),
    Settings(R.string.hidden_root_settings_c7f73b, DashboardIcon.Settings),
}

private enum class DashboardDestination(
    val titleRes: Int,
    val tab: DashboardTab = DashboardTab.Home,
) {
    Home(R.string.hidden_root_your_space_4c5305),
    PeopleRoot(R.string.nav_people, DashboardTab.People),
    RecordsRoot(R.string.nav_records, DashboardTab.Records),
    TrustedContacts(R.string.hidden_root_trusted_contacts_515bbf, DashboardTab.People),
    Profile(R.string.hidden_root_your_information_dda1e0, DashboardTab.People),
    ShareLocation(R.string.hidden_root_share_location_4c2bf5),
    NearbyServices(R.string.nearby_title),
    Messages(R.string.hidden_root_messages_f1702b, DashboardTab.People),
    Archive(R.string.hidden_root_archived_conversations_8e8026, DashboardTab.People),
    Assistant(R.string.hidden_root_app_help_6029e8),
    Documents(R.string.hidden_root_documents_687c82, DashboardTab.Records),
    Notes(R.string.hidden_root_notes_incidents_8d00c0, DashboardTab.Records),
    Resources(R.string.hidden_root_resources_87df60),
    Support(R.string.hidden_root_support_f32d5a, DashboardTab.People),
    Updates(R.string.hidden_root_updates_c76d18, DashboardTab.People),
    Settings(R.string.hidden_root_settings_c7f73b, DashboardTab.Settings),
    ChangePin(R.string.hidden_root_change_privacy_pin_41935a, DashboardTab.Settings),
    AlertCode(R.string.hidden_root_emergency_alert_code_288fbd, DashboardTab.Settings),
    WalkingAlone(R.string.walk_title),
    CallMeOut(R.string.callout_title),
    Duress(R.string.duress_settings_title, DashboardTab.Settings),
    CoDesign(R.string.codesign_title, DashboardTab.Settings),
    Wallet(R.string.hidden_root_emergency_wallet_912584),
    AlertReceipts(R.string.alert_receipts_title),
    FakeCall(R.string.fake_call_title),
    Medical(R.string.preparation_medical_title, DashboardTab.Records),
    SafetyPlan(R.string.preparation_plan_title),
    TechSafetyCheck(R.string.tech_safety_title),
    CheckIn(R.string.checkin_title),
    CodeWord(R.string.codeword_title),
    NextChapter(R.string.chapter_title),
    WwfCheckIn(R.string.wwf_intake),
    WwfContact(R.string.wwf_update_contact),
    SimpleHome(R.string.hidden_root_your_space_4c5305),
    GetHelp(R.string.wwf_get_help),
    MyPlan(R.string.wwf_plan),
    GoingDark(R.string.wwf_dark),
    LogItNow(R.string.log_now_title),
    PetsCard(R.string.support_pets_title),
    SubstanceCard(R.string.support_substance_title),
}

private data class DashboardFeature(
    val labelRes: Int,
    val icon: DashboardIcon,
    val destination: DashboardDestination,
)

private val dashboardFeatures = listOf(
    DashboardFeature(R.string.log_now_tile, DashboardIcon.Notes, DashboardDestination.LogItNow),
    DashboardFeature(R.string.alert_receipts_title, DashboardIcon.Messages, DashboardDestination.AlertReceipts),
    DashboardFeature(R.string.preparation_medical_title, DashboardIcon.Notes, DashboardDestination.Medical),
    DashboardFeature(R.string.preparation_plan_title, DashboardIcon.Notes, DashboardDestination.SafetyPlan),
    DashboardFeature(R.string.tech_safety_title, DashboardIcon.Settings, DashboardDestination.TechSafetyCheck),
    DashboardFeature(R.string.checkin_title, DashboardIcon.Notes, DashboardDestination.CheckIn),
    DashboardFeature(R.string.chapter_title, DashboardIcon.Resources, DashboardDestination.NextChapter),
    DashboardFeature(R.string.support_pets_tile, DashboardIcon.Resources, DashboardDestination.PetsCard),
    DashboardFeature(R.string.support_substance_tile, DashboardIcon.Resources, DashboardDestination.SubstanceCard),
    DashboardFeature(R.string.hidden_root_your_information_dda1e0, DashboardIcon.Contacts, DashboardDestination.Profile),
    DashboardFeature(R.string.hidden_root_trusted_contacts_515bbf, DashboardIcon.Contacts, DashboardDestination.TrustedContacts),
    DashboardFeature(R.string.hidden_root_share_location_4c2bf5, DashboardIcon.Location, DashboardDestination.ShareLocation),
    DashboardFeature(R.string.nearby_title, DashboardIcon.Map, DashboardDestination.NearbyServices),
    DashboardFeature(R.string.hidden_root_messages_f1702b, DashboardIcon.Messages, DashboardDestination.Messages),
    DashboardFeature(R.string.hidden_root_app_help_6029e8, DashboardIcon.Assistant, DashboardDestination.Assistant),
    DashboardFeature(R.string.hidden_root_emergency_wallet_912584, DashboardIcon.Documents, DashboardDestination.Wallet),
    DashboardFeature(R.string.hidden_root_documents_687c82, DashboardIcon.Documents, DashboardDestination.Documents),
    DashboardFeature(R.string.hidden_root_notes_incidents_8d00c0, DashboardIcon.Notes, DashboardDestination.Notes),
    DashboardFeature(R.string.hidden_root_resources_87df60, DashboardIcon.Resources, DashboardDestination.Resources),
    DashboardFeature(R.string.fake_call_title, DashboardIcon.Support, DashboardDestination.FakeCall),
    DashboardFeature(R.string.walk_title, DashboardIcon.Location, DashboardDestination.WalkingAlone),
    DashboardFeature(R.string.callout_title, DashboardIcon.Messages, DashboardDestination.CallMeOut),
    DashboardFeature(R.string.codeword_title, DashboardIcon.Contacts, DashboardDestination.CodeWord),
    DashboardFeature(R.string.hidden_root_support_f32d5a, DashboardIcon.Support, DashboardDestination.Support),
    DashboardFeature(R.string.hidden_root_updates_c76d18, DashboardIcon.Updates, DashboardDestination.Updates),
)


private fun dashboardRoot(tab: DashboardTab) = when (tab) {
    DashboardTab.Home -> DashboardDestination.Home
    DashboardTab.People -> DashboardDestination.PeopleRoot
    DashboardTab.Records -> DashboardDestination.RecordsRoot
    DashboardTab.Settings -> DashboardDestination.Settings
}

private fun DashboardDestination.isSectionRoot() = this == DashboardDestination.Home ||
    this == DashboardDestination.PeopleRoot || this == DashboardDestination.RecordsRoot

@Composable
fun DashboardScreen(
    onQuickExit: () -> Unit,
    /** Pretend (duress) space: only neutral tiles show, never safety features (story 92). */
    decoyMode: Boolean = false,
    startInDocuments: Boolean = false,
    /** Opens "Log it now" first, e.g. to show a photo being added after unlock (#125). */
    startInLogItNow: Boolean = false,
    alertReceiptsContent: (@Composable (Modifier) -> Unit)? = null,
    /** Pets (#130) and substance-use (#131) support cards; null keeps the prototype placeholder. */
    supportCardContent: (@Composable (ca.weeklydeals.app.ui.supportcards.SupportCard, Modifier) -> Unit)? = null,
    checkInContent: (@Composable (onOpenLocation: () -> Unit, Modifier) -> Unit)? = null,
    nextChapterContent: (@Composable (
        initialModule: ca.weeklydeals.app.data.chapter.ChapterModule?,
        onConsumedInitialModule: () -> Unit,
        onBack: () -> Unit,
        Modifier,
    ) -> Unit)? = null,
    startInSafetyPlan: Boolean = false,
    safetyPlanLinks: ca.weeklydeals.app.ui.preparation.SafetyPlanLinks = ca.weeklydeals.app.ui.preparation.SafetyPlanLinks(),
    preparationContent: (@Composable (Boolean, ca.weeklydeals.app.ui.preparation.SafetyPlanLinks, Modifier) -> Unit)? = null,
    documentsState: ca.weeklydeals.app.ui.documents.DocumentsUiState = ca.weeklydeals.app.ui.documents.DocumentsUiState(),
    pendingDocumentUri: android.net.Uri? = null,
    onPickDocument: (Boolean) -> Unit = {},
    onTakeDocumentPhoto: (() -> Unit)? = null,
    onImportDocument: (android.net.Uri, ca.weeklydeals.app.data.local.entity.DocCategory, Boolean) -> Unit = { _, _, _ -> },
    onCreateDocumentInvite: () -> Unit = {},
    onAcceptDocumentInvite: (String) -> Unit = {},
    onRefreshDocuments: () -> Unit = {},
    onShareDocument: (String, ca.weeklydeals.app.data.remote.DocumentCase?, List<ca.weeklydeals.app.data.remote.DocumentTrustedContact>) -> Unit = { _, _, _ -> },
    onRevokeDocument: (String) -> Unit = {},
    /** Deletes a document after confirmation (#117); null hides the Delete button. */
    onDeleteDocument: ((String) -> Unit)? = null,
    journalTools: ca.weeklydeals.app.data.repository.NoteRepository? = null,
    wwfIntake: ca.weeklydeals.app.data.checkin.IntakeRepository? = null,
    wwfUid: String = "",
    startWwfSos: () -> Boolean = { false },
    shortcutSettings: ca.weeklydeals.app.data.settings.PrivateSettingsStore? = null,
    onSaveRedacted: ((android.graphics.Bitmap) -> Unit)? = null,
    onPreviewDocument: (String) -> Unit = {},
    onPreviewSharedDocument: (ca.weeklydeals.app.data.remote.SharedDocument) -> Unit = {},
    onCloseDocumentPreview: () -> Unit = {},
    archiveState: ca.weeklydeals.app.ui.archive.ArchiveUiState = ca.weeklydeals.app.ui.archive.ArchiveUiState(),
    archiveLabels: Map<String, String> = emptyMap(),
    onOpenArchive: (String) -> Unit = {},
    onCloseArchive: () -> Unit = {},
    onDeleteArchive: (String) -> Unit = {},
    onArchiveConversation: () -> Unit = {},
    profileState: ProfileUiState = ProfileUiState(),
    onSaveProfile: (ProfileEntity) -> Unit = {},
    onReloadProfile: () -> Unit = {},
    onRetryProfileSharing: () -> Unit = {},
    trustedContactsState: TrustedContactsUiState = TrustedContactsUiState(),
    pairingAvailable: Boolean = false,
    onRetryTrustedContacts: () -> Unit = {},
    onSaveTrustedContact: (id: String?, draft: TrustedContactDraft) -> Unit = { _, _ -> },
    onRemoveTrustedContact: (id: String) -> Unit = {},
    onSetSosRecipient: (id: String, selected: Boolean) -> Unit = { _, _ -> },
    onMoveContact: (id: String, up: Boolean) -> Unit = { _, _ -> },
    onInviteTrustedContact: (id: String) -> Unit = {},
    onAcceptTrustedContactInvite: (String) -> Unit = {},
    onRefreshTrustedContactPairings: () -> Unit = {},
    chatState: ChatUiState = ChatUiState(),
    voiceChatContext: ca.weeklydeals.app.data.voice.VoiceChatContext? = null,
    onSendChatMessage: (String) -> Unit = {},
    onSelectChatExpiry: (ChatExpiryOption) -> Unit = {},
    onSelectChatThread: (String) -> Unit = {},
    onRefreshMessagePairings: () -> Unit = {},
    resourcesState: ResourcesUiState = ResourcesUiState(isLoading = false),
    onRefreshResources: () -> Unit = {},
    onSaveResourceCard: (suspend (String, String) -> Unit)? = null,
    onRetryResources: () -> Unit = {},
    notesIncidentsState: NotesIncidentsUiState = NotesIncidentsUiState(),
    onRetryNotes: () -> Unit = {},
    onSaveJournalEntry: (id: String?, draft: JournalEntryDraft) -> Unit = { _, _ -> },
    onDeleteJournalEntry: (id: String) -> Unit = {},
    onViewJournalPhoto: (String) -> Unit = {},
    onDismissJournalPhoto: () -> Unit = {},
    updatesState: UpdatesUiState = UpdatesUiState(),
    onOpenUpdate: (UpdateUiModel) -> Unit = {},
    onRetryUpdates: () -> Unit = {},
    onViewingMessagesChanged: (Boolean) -> Unit = {},
    /** Anonymous support (#34); null keeps the prototype placeholder on the Support tile. */
    supportContent: (@Composable (Modifier) -> Unit)? = null,
    /** The survivor's support case id; updates for it open Support instead of Messages. */
    supportConversationId: String? = null,
    /** Last-seen sharing switch (#31.3) shown on Trusted contacts. */
    lastSeenSharingCard: (@Composable () -> Unit)? = null,
    shareLocationContent: (@Composable (Modifier) -> Unit)? = null,
    /** Nearby hospitals and police (#48); null keeps the prototype placeholder on its tile. */
    nearbyServicesContent: (@Composable (Modifier) -> Unit)? = null,
    /** Change Passcode (#42.1); null keeps the prototype placeholder on the Settings tab. */
    changePinContent: (@Composable (Modifier) -> Unit)? = null,
    /** Emergency alert code (12.1); null hides its Settings entry. */
    alertCodeContent: (@Composable (Modifier) -> Unit)? = null,
    /** Duress PIN (story 92); null hides its Settings entry. */
    duressContent: (@Composable (Modifier) -> Unit)? = null,
    /** Co-design review session (story 109); null hides its screen. */
    coDesignContent: (@Composable (canTry: (ca.weeklydeals.app.data.codesign.CoDesignTryTarget) -> Boolean, onTryFeature: (ca.weeklydeals.app.data.codesign.CoDesignTryTarget) -> Unit, Modifier) -> Unit)? = null,
    settingsContent: (@Composable (onChangePin: () -> Unit, onAlertCode: () -> Unit, onDuress: () -> Unit, onCoDesign: () -> Unit, Modifier) -> Unit)? = null,
    helpContent: (@Composable (Modifier) -> Unit)? = null,
    helpWithChapterContent: (@Composable (onOpenChapter: (ca.weeklydeals.app.data.chapter.ChapterModule) -> Unit, Modifier) -> Unit)? = null,
    walletContent: (@Composable (onBack: () -> Unit, Modifier) -> Unit)? = null,
    /** "Log it now" one-line private save (#125); null keeps the prototype placeholder on its tile. */
    logItNowContent: (@Composable (onQuickExit: () -> Unit, Modifier) -> Unit)? = null,
    /** Fake incoming call scheduling (63.1); null keeps the prototype placeholder on its tile. */
    fakeCallContent: (@Composable (onBack: () -> Unit, Modifier) -> Unit)? = null,
    /** A card above the home tiles, such as "Finish setting up" (#56); null shows none. */
    homeCard: (@Composable () -> Unit)? = null,
    /** Private in-app browser session (#113); null creates one from LocalContext. */
    privateBrowserSession: ca.weeklydeals.app.ui.resources.PrivateBrowserSession? = null,
    /** Hold-until-safe walking button (story 110); null shows the placeholder. */
    walkingAloneContent: (@Composable (Modifier) -> Unit)? = null,
    /** "Need an excuse to leave?" (story 111); gets a callback that opens Fake call. */
    callMeOutContent: (@Composable (onFakeCall: () -> Unit, Modifier) -> Unit)? = null,
    codeWordContent: (@Composable (Modifier) -> Unit)? = null,
) {
    var privateBrowserUrl by remember { mutableStateOf<String?>(null) }
    val activeBrowserUrl = privateBrowserUrl
    if (activeBrowserUrl != null) {
        ca.weeklydeals.app.ui.resources.PrivateBrowserScreen(
            url = activeBrowserUrl,
            onClose = { privateBrowserUrl = null },
            session = privateBrowserSession,
            onQuickExit = onQuickExit,
        )
        return
    }
    androidx.compose.runtime.CompositionLocalProvider(
        ca.weeklydeals.app.ui.resources.LocalPrivateBrowser provides { url ->
            ca.weeklydeals.app.ui.resources.PrivateBrowserPolicy.normalizeUrl(url)?.let {
                privateBrowserUrl = it
            }
        },
    ) {
    val homePreferences = shortcutSettings?.state?.collectAsState()?.value
    val useSimpleHome = homePreferences?.fullHome == false && !decoyMode
    val intakeId = homePreferences?.lastIntakeId?.takeIf { wwfUid.isNotEmpty() && it.startsWith(wwfUid + ":") }?.substringAfter(":")
    var planCards by remember { mutableStateOf(emptyList<ca.weeklydeals.app.data.checkin.PlanCard>()) }
    var sosUnavailable by remember { mutableStateOf(false) }
    val homeScope = rememberCoroutineScope()
    val shortcuts = shortcutSettings?.state?.collectAsState()?.value?.dashboardShortcuts.orEmpty()
    var editShortcuts by remember { mutableStateOf(false) }
    var pendingChapterModule by remember { mutableStateOf<ca.weeklydeals.app.data.chapter.ChapterModule?>(null) }
    if (editShortcuts && shortcutSettings != null) {
        val scope = rememberCoroutineScope()
        var chosen by remember { mutableStateOf(shortcuts.toSet()) }
        var failed by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        ca.weeklydeals.app.ui.entries.SharingDialog("Choose three dashboard actions", { editShortcuts = false }, onQuickExit) {
            dashboardFeatures.forEach { feature ->
                val id = feature.destination.name
                ca.weeklydeals.app.ui.entries.ShareChoice(stringResource(feature.labelRes), id in chosen,
                    !busy && (chosen.size < 3 || id in chosen)) { chosen = if (id in chosen) chosen - id else chosen + id }
            }
            if (failed) Text("Couldnâ€™t save shortcuts. Try again.")
            fun save(items: List<String>) {
                busy = true
                scope.launch {
                    failed = !ca.weeklydeals.app.ui.entries.confirmed { shortcutSettings.setDashboardShortcuts(items) }
                    busy = false
                    if (!failed) editShortcuts = false
                }
            }
            Button(enabled = !busy && chosen.size == 3, onClick = { save(chosen.toList()) }) { Text("Use these three actions") }
            TextButton(enabled = !busy, onClick = { save(emptyList()) }) { Text("Use full dashboard") }
        }
    }
    var destination by remember {
        mutableStateOf(
            when {
                startInDocuments -> DashboardDestination.Documents
                startInLogItNow -> DashboardDestination.LogItNow
                startInSafetyPlan -> DashboardDestination.SafetyPlan
                useSimpleHome -> DashboardDestination.SimpleHome
                else -> DashboardDestination.Home
            },
        )
    }
    // Nearby services is also opened from the Safety Plan, and Back returns there.
    var nearbyServicesBack by remember { mutableStateOf(DashboardDestination.Home) }
    // When a feature screen was opened via "Try it" from the co-design session, Back returns there.
    var returnToCoDesign by remember { mutableStateOf(false) }
    val tryTargetDestination: (ca.weeklydeals.app.data.codesign.CoDesignTryTarget) -> DashboardDestination? = { target ->
        when (target) {
            ca.weeklydeals.app.data.codesign.CoDesignTryTarget.DURESS -> if (duressContent != null) DashboardDestination.Duress else null
            ca.weeklydeals.app.data.codesign.CoDesignTryTarget.SOS -> if (shareLocationContent != null) DashboardDestination.ShareLocation else null
            ca.weeklydeals.app.data.codesign.CoDesignTryTarget.NOTES -> DashboardDestination.Notes
            ca.weeklydeals.app.data.codesign.CoDesignTryTarget.RESOURCES -> DashboardDestination.Resources
            ca.weeklydeals.app.data.codesign.CoDesignTryTarget.NEXT_CHAPTER -> null
        }
    }
    // Lets the caller mark a chat's updates read while it is actually on screen.
    LaunchedEffect(destination) { onViewingMessagesChanged(destination == DashboardDestination.Messages) }
    BackHandler(enabled = destination != DashboardDestination.SimpleHome && (destination != DashboardDestination.Home || useSimpleHome)) {
        if (useSimpleHome && destination == DashboardDestination.GetHelp) {
            destination = DashboardDestination.SimpleHome
        } else if (returnToCoDesign) {
            returnToCoDesign = false
            destination = DashboardDestination.CoDesign
        } else {
            destination = when (destination) {
                DashboardDestination.WwfCheckIn, DashboardDestination.WwfContact -> if(intakeId == null) DashboardDestination.GetHelp else DashboardDestination.Settings
                DashboardDestination.GetHelp -> if (wwfIntake != null && intakeId == null) DashboardDestination.WwfCheckIn else if(useSimpleHome) DashboardDestination.SimpleHome else DashboardDestination.Home
                DashboardDestination.Home, DashboardDestination.MyPlan -> if (useSimpleHome) DashboardDestination.SimpleHome else DashboardDestination.Home
                DashboardDestination.GoingDark -> DashboardDestination.MyPlan
                DashboardDestination.PeopleRoot, DashboardDestination.RecordsRoot, DashboardDestination.Settings -> DashboardDestination.Home
                DashboardDestination.ChangePin, DashboardDestination.AlertCode, DashboardDestination.Duress, DashboardDestination.CoDesign -> DashboardDestination.Settings
                DashboardDestination.NearbyServices -> nearbyServicesBack
                else -> dashboardRoot(destination.tab)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(destination.titleRes),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        color = DealsGreen,
                    )
                    QuickExitButton(onClick = onQuickExit)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when (destination) {
                        DashboardDestination.Home -> stringResource(R.string.nav_safety_subtitle)
                        DashboardDestination.PeopleRoot -> stringResource(R.string.nav_people_subtitle)
                        DashboardDestination.RecordsRoot -> stringResource(R.string.nav_records_subtitle)
                        DashboardDestination.TrustedContacts -> stringResource(R.string.hidden_root_people_you_choose_to_trust_9afffc)
                        DashboardDestination.Profile -> stringResource(R.string.hidden_root_choose_what_you_share_a9e854)
                        DashboardDestination.Messages -> stringResource(R.string.hidden_root_a_private_conversation_337a64)
                        DashboardDestination.Assistant -> stringResource(R.string.private_help_subtitle)
                        DashboardDestination.Wallet -> stringResource(R.string.private_wallet_subtitle)
                        DashboardDestination.LogItNow -> stringResource(R.string.log_now_subtitle)
                        DashboardDestination.PetsCard -> stringResource(R.string.support_pets_subtitle)
                        DashboardDestination.SubstanceCard -> stringResource(R.string.support_substance_subtitle)
                        DashboardDestination.FakeCall -> stringResource(R.string.fake_call_subtitle)
                        DashboardDestination.CheckIn -> stringResource(R.string.checkin_subtitle)
                        DashboardDestination.NextChapter -> stringResource(R.string.chapter_hub_heading)
                        DashboardDestination.Medical -> stringResource(R.string.preparation_medical_subtitle)
                        DashboardDestination.SafetyPlan -> stringResource(R.string.preparation_plan_subtitle)
                        DashboardDestination.TechSafetyCheck -> stringResource(R.string.tech_safety_subtitle)
                        DashboardDestination.Notes -> stringResource(R.string.hidden_root_a_private_journal_and_incident_log_c1d194)
                        DashboardDestination.Resources -> stringResource(R.string.hidden_root_find_local_support_f4f468)
                        DashboardDestination.NearbyServices ->
                            if (nearbyServicesContent != null) stringResource(R.string.nearby_subtitle) else stringResource(R.string.hidden_root_prototype_preview_43b282)
                        DashboardDestination.ShareLocation ->
                            if (shareLocationContent != null) stringResource(R.string.hidden_root_share_where_you_are_with_people_you_trust_ed4868) else stringResource(R.string.hidden_root_prototype_preview_43b282)
                        DashboardDestination.Updates -> stringResource(R.string.hidden_root_what_s_new_from_the_people_you_trust_0684f3)
                        DashboardDestination.Support ->
                            if (supportContent != null) stringResource(R.string.hidden_root_private_help_from_a_support_worker_c68a22) else stringResource(R.string.hidden_root_prototype_preview_43b282)
                        DashboardDestination.Settings ->
                            if (changePinContent != null) stringResource(R.string.hidden_root_your_space_your_way_a0198f) else stringResource(R.string.hidden_root_prototype_preview_43b282)
                        DashboardDestination.ChangePin -> stringResource(R.string.hidden_root_keep_your_code_private_dea611)
                        DashboardDestination.AlertCode -> stringResource(R.string.hidden_root_send_an_alert_without_opening_this_space_bba1e3)
                        DashboardDestination.Duress -> stringResource(R.string.duress_subtitle)
                        DashboardDestination.CoDesign -> stringResource(R.string.codesign_subtitle)
                        DashboardDestination.Archive -> stringResource(R.string.hidden_root_archive_subtitle)
                        DashboardDestination.Documents -> stringResource(R.string.hidden_root_documents_subtitle)
                        DashboardDestination.AlertReceipts -> stringResource(R.string.alert_receipts_subtitle)
                        DashboardDestination.WalkingAlone -> stringResource(R.string.walk_subtitle)
                        DashboardDestination.CallMeOut -> stringResource(R.string.callout_subtitle)
                        DashboardDestination.CodeWord -> stringResource(R.string.codeword_subtitle)
                        DashboardDestination.SimpleHome, DashboardDestination.GetHelp, DashboardDestination.MyPlan,
                        DashboardDestination.WwfCheckIn, DashboardDestination.WwfContact, DashboardDestination.GoingDark -> ""
                        // No else: a new screen must name its own subtitle instead of falling back to a placeholder.
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsText,
                )
            }
        },
        bottomBar = {
            if (destination !in listOf(DashboardDestination.SimpleHome, DashboardDestination.GetHelp, DashboardDestination.MyPlan, DashboardDestination.GoingDark, DashboardDestination.WwfCheckIn, DashboardDestination.WwfContact)) DashboardNavigation(
                selectedTab = destination.tab,
                unreadUpdates = updatesState.unreadCount,
                onDestinationSelected = {
                    returnToCoDesign = false
                    destination = it
                },
            )
        },
    ) { padding ->
        if (destination in listOf(DashboardDestination.WwfContact, DashboardDestination.WwfCheckIn) && wwfIntake != null) {
            ca.weeklydeals.app.ui.checkin.WwfCheckIn(wwfIntake, if(destination == DashboardDestination.WwfContact) intakeId else null,
                onAccepted = { id, cards ->
                    if (destination == DashboardDestination.WwfCheckIn) planCards = cards
                    shortcutSettings?.setLastIntake(wwfUid + ":" + id)
                },
                onFinish = { destination = if(useSimpleHome) DashboardDestination.SimpleHome else DashboardDestination.Home },
                onHelp = { destination = DashboardDestination.GetHelp }, modifier = Modifier.fillMaxSize().padding(padding))
        } else if (destination == DashboardDestination.SimpleHome) {
            SimpleHomeScreen(
                showWarning = homePreferences?.warningDismissed == false,
                dismissWarning = { homeScope.launch { shortcutSettings?.dismissWarning() } },
                onHelp = { destination = DashboardDestination.GetHelp },
                onLog = { destination = DashboardDestination.LogItNow },
                onPlan = { destination = DashboardDestination.MyPlan },
                onMore = { destination = DashboardDestination.Home },
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        } else if (destination == DashboardDestination.GetHelp || destination == DashboardDestination.MyPlan) {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp)) {
                if (destination == DashboardDestination.GetHelp) {
                    item { Button(onClick = { sosUnavailable = !startWwfSos() }) { Text(stringResource(R.string.wwf_sos)) } }
                    if(sosUnavailable) item { Text(stringResource(R.string.wwf_countdown_unavailable)) }
                    item { ca.weeklydeals.app.ui.checkin.CrisisCard(offerText = true) }
                    if(wwfIntake != null) item { TextButton(onClick={destination=DashboardDestination.WwfCheckIn}) { Text(stringResource(R.string.wwf_intake)) } }
                } else {
                    if (wwfIntake != null && intakeId == null) item {
                        Text(stringResource(R.string.wwf_setup_status))
                        Button(onClick = { destination = DashboardDestination.WwfCheckIn }) {
                            Text(stringResource(R.string.wwf_begin_checkin))
                        }
                    }
                    items(planCards) { card ->
                        val target = when(card) {
                            ca.weeklydeals.app.data.checkin.PlanCard.PETS -> DashboardDestination.PetsCard
                            ca.weeklydeals.app.data.checkin.PlanCard.SUBSTANCE_SUPPORT -> DashboardDestination.SubstanceCard
                            ca.weeklydeals.app.data.checkin.PlanCard.STALKING_LOG -> DashboardDestination.LogItNow
                            ca.weeklydeals.app.data.checkin.PlanCard.CRISIS_MEDICAL -> DashboardDestination.GetHelp
                            else -> DashboardDestination.SafetyPlan
                        }
                        TextButton(onClick={destination=target}) { Text(androidx.compose.ui.res.stringArrayResource(R.array.wwf_cards)[card.ordinal]) }
                    }
                    items(listOf(DashboardDestination.SafetyPlan, DashboardDestination.NextChapter, DashboardDestination.GoingDark,
                        DashboardDestination.PetsCard, DashboardDestination.SubstanceCard)) { target ->
                        Button(onClick = { destination = target }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(target.titleRes)) }
                    }
                }
            }
        } else if (destination == DashboardDestination.GoingDark) {
            GoingDarkScreen(shortcutSettings, Modifier.fillMaxSize().padding(padding))
        } else if (destination.isSectionRoot()) {
            Crossfade(targetState = destination, animationSpec = androidx.compose.animation.core.tween(150), label = "privateSection", modifier = Modifier.fillMaxSize().padding(padding)) { section ->
                val simple = section == DashboardDestination.Home && shortcuts.isNotEmpty()
                val features = if (decoyMode && section == DashboardDestination.Home) {
                    // The pretend space's Home lists the everyday tiles, so it never looks empty.
                    dashboardFeatures.filter { DecoyDashboard.shows(it.destination.name, decoyMode = true) }
                } else (if (simple) shortcuts.mapNotNull { id -> dashboardFeatures.find { it.destination.name == id } }
                    else dashboardFeatures.filter { it.destination.tab == section.tab })
                    .filter { DecoyDashboard.shows(it.destination.name, decoyMode) }
                val configuration = androidx.compose.ui.platform.LocalConfiguration.current
                val columns = if (simple || configuration.screenWidthDp < 360 || configuration.fontScale >= 1.4f) 1 else 2
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("dashboardFeatures"),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (section == DashboardDestination.Home && shortcutSettings != null) item {
                        TextButton(onClick = { editShortcuts = true }) { Text(if (simple) "Edit one-step dashboard" else "Choose a one-step dashboard") }
                    }
                    if (section == DashboardDestination.Home && !simple) homeCard?.let { card -> item(key = "homeCard") { card() } }
                    if (!simple) item(key = "intro") {
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(24.dp)) {
                            Column(Modifier.padding(22.dp)) {
                                Text(stringResource(when(section.tab) {
                                    DashboardTab.People -> R.string.nav_people_intro
                                    DashboardTab.Records -> R.string.nav_records_intro
                                    else -> R.string.nav_safety_intro
                                }), fontFamily = FontFamily.Serif, style = MaterialTheme.typography.headlineMedium, color = DealsGreen)
                                Spacer(Modifier.height(10.dp))
                                Text(stringResource(R.string.nav_private_control), color = DealsText, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (section == DashboardDestination.RecordsRoot && journalTools != null) item {
                        JournalBackupTools(journalTools, onQuickExit)
                    }
                    if (section == DashboardDestination.PeopleRoot) item(key = "sharingTools") {
                        ca.weeklydeals.app.ui.entries.SharingTools(onQuickExit)
                    }
                    items(features.chunked(columns)) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { feature ->
                                Surface(
                                    onClick = {
                                        if (feature.destination == DashboardDestination.NearbyServices) nearbyServicesBack = section
                                        destination = feature.destination
                                    },
                                    modifier = Modifier.weight(1f).animateContentSize(),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f)),
                                ) {
                                    Column(Modifier.heightIn(min = 140.dp).padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                        FeatureIcon(feature.icon, Modifier.size(32.dp))
                                        Spacer(Modifier.height(14.dp))
                                        Text(stringResource(feature.labelRes), color = DealsText, style = MaterialTheme.typography.titleSmall)
                                        Text(stringResource(R.string.nav_open_feature), color = DealsMuted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                                    }
                                }
                            }
                            if (row.size < columns) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else if (destination == DashboardDestination.AlertReceipts) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = dashboardRoot(destination.tab) }) { Text(stringResource(R.string.preparation_back)) }
                alertReceiptsContent?.invoke(Modifier.weight(1f)) ?: Text("Alert acknowledgments unavailable.")
            }
        } else if (destination == DashboardDestination.Documents) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = dashboardRoot(destination.tab) }) { Text(stringResource(R.string.hidden_root_your_space_63050c)) }
                ca.weeklydeals.app.ui.documents.DocumentsScreen(documentsState, pendingDocumentUri, onPickDocument,
                    onImportDocument, onCreateDocumentInvite, onAcceptDocumentInvite, onRefreshDocuments, onShareDocument,
                    onRevokeDocument, onPreviewDocument, onPreviewSharedDocument, onCloseDocumentPreview, Modifier.weight(1f), onSaveRedacted,
                    onTakePhoto = onTakeDocumentPhoto, onDelete = onDeleteDocument)
            }
        } else if (destination == DashboardDestination.Medical || destination == DashboardDestination.SafetyPlan) {
            var showSignalCard by remember { mutableStateOf(false) }
            if (showSignalCard) {
                Column(Modifier.fillMaxSize().padding(padding)) {
                    ca.weeklydeals.app.ui.resources.SignalForHelpScreen(onClose = { showSignalCard = false })
                }
            } else Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = dashboardRoot(destination.tab) }) { Text(stringResource(R.string.preparation_back)) }
                if (destination == DashboardDestination.SafetyPlan) {
                    TextButton(onClick = { showSignalCard = true }, modifier = Modifier.testTag("safetyPlanSignal")) {
                        Text(stringResource(R.string.signal_open))
                    }
                }
                // "See more services" opens the map (#48), or Resources when the map isn't available.
                val planLinks = safetyPlanLinks.copy(openServices = {
                    if (nearbyServicesContent != null) {
                        nearbyServicesBack = destination
                        destination = DashboardDestination.NearbyServices
                    } else {
                        destination = DashboardDestination.Resources
                    }
                })
                preparationContent?.invoke(destination == DashboardDestination.Medical, planLinks, Modifier.weight(1f))
                    ?: Text("Unlock your private store to continue.")
            }
        } else if (destination == DashboardDestination.Archive) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = DashboardDestination.Messages }) { Text(stringResource(R.string.hidden_root_messages_774ba6)) }
                ca.weeklydeals.app.ui.archive.ArchiveScreen(archiveState, archiveLabels,
                    onOpenArchive, onCloseArchive, onDeleteArchive, Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.Profile) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = dashboardRoot(destination.tab) }) { Text(stringResource(R.string.hidden_root_your_space_63050c)) }
                ProfileScreen(profileState, onSaveProfile, onReloadProfile,
                    onRetryProfileSharing, Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.TrustedContacts) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = { destination = dashboardRoot(destination.tab) },
                    modifier = Modifier.testTag("trustedContactsBackHome"),
                ) {
                    Text(stringResource(R.string.hidden_root_your_space_63050c))
                }
                TrustedContactsScreen(
                    state = trustedContactsState,
                    onQuickExit = onQuickExit,
                    pairingAvailable = pairingAvailable,
                    onRetry = onRetryTrustedContacts,
                    onSaveContact = onSaveTrustedContact,
                    onRemoveContact = onRemoveTrustedContact,
                    onSetSosRecipient = onSetSosRecipient,
                    onMoveContact = onMoveContact,
                    onInviteContact = onInviteTrustedContact,
                    onAcceptInvite = onAcceptTrustedContactInvite,
                    onRefreshPairings = onRefreshTrustedContactPairings,
                    modifier = Modifier.weight(1f),
                    lastSeenSharingCard = lastSeenSharingCard,
                )
            }
        } else if (destination == DashboardDestination.Notes) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = {
                        if (returnToCoDesign) {
                            returnToCoDesign = false
                            destination = DashboardDestination.CoDesign
                        } else {
                            destination = dashboardRoot(destination.tab)
                        }
                    },
                    modifier = Modifier.testTag("notesBackHome"),
                ) {
                    Text(stringResource(if (returnToCoDesign) R.string.codesign_back_to_session else R.string.hidden_root_your_space_63050c))
                }
                NotesIncidentsScreen(
                    state = notesIncidentsState,
                    onQuickExit = onQuickExit,
                    onRetry = onRetryNotes,
                    onSaveEntry = onSaveJournalEntry,
                    onDeleteEntry = onDeleteJournalEntry,
                    onViewPhoto = onViewJournalPhoto,
                    onDismissPhotoPreview = onDismissJournalPhoto,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (destination == DashboardDestination.Resources) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = {
                        if (returnToCoDesign) {
                            returnToCoDesign = false
                            destination = DashboardDestination.CoDesign
                        } else {
                            destination = dashboardRoot(destination.tab)
                        }
                    },
                    modifier = Modifier.testTag("resourcesBackHome"),
                ) {
                    Text(stringResource(if (returnToCoDesign) R.string.codesign_back_to_session else R.string.hidden_root_your_space_63050c))
                }
                ResourcesScreen(
                    state = resourcesState,
                    onRefresh = onRefreshResources,
                    onRetry = onRetryResources,
                    onSaveCard = onSaveResourceCard,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (destination == DashboardDestination.TechSafetyCheck) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = { destination = dashboardRoot(destination.tab) },
                    modifier = Modifier.testTag("techSafetyBackHome"),
                ) { Text(stringResource(R.string.hidden_root_your_space_63050c)) }
                ca.weeklydeals.app.ui.techsafety.TechSafetyRoute(Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.CheckIn) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = dashboardRoot(destination.tab) }) { Text(stringResource(R.string.hidden_root_your_space_63050c)) }
                if (checkInContent != null) checkInContent({ destination = DashboardDestination.ShareLocation }, Modifier.weight(1f))
                else Text(stringResource(R.string.checkin_unavailable))
            }
        } else if (destination == DashboardDestination.NextChapter && nextChapterContent != null) {
            nextChapterContent(
                pendingChapterModule,
                { pendingChapterModule = null },
                { destination = dashboardRoot(destination.tab) },
                Modifier.fillMaxSize().padding(padding),
            )
        } else if (destination == DashboardDestination.ShareLocation && shareLocationContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = {
                        if (returnToCoDesign) {
                            returnToCoDesign = false
                            destination = DashboardDestination.CoDesign
                        } else {
                            destination = dashboardRoot(destination.tab)
                        }
                    },
                    modifier = Modifier.testTag("shareLocationBackHome"),
                ) {
                    Text(stringResource(if (returnToCoDesign) R.string.codesign_back_to_session else R.string.hidden_root_your_space_63050c))
                }
                shareLocationContent(Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.NearbyServices && nearbyServicesContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = { destination = nearbyServicesBack },
                    modifier = Modifier.testTag("nearbyServicesBack"),
                ) {
                    Text(
                        if (nearbyServicesBack == DashboardDestination.Home) stringResource(R.string.hidden_root_your_space_63050c)
                        else stringResource(R.string.nearby_back_to_plan),
                    )
                }
                nearbyServicesContent(Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.Messages) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = { destination = dashboardRoot(destination.tab) },
                    modifier = Modifier.testTag("chatBackHome"),
                ) {
                    Text(stringResource(R.string.hidden_root_your_space_63050c))
                }
                ChatScreen(
                    voiceContext = voiceChatContext,
                    state = chatState,
                    onSendMessage = onSendChatMessage,
                    onSelectExpiry = onSelectChatExpiry,
                    onSelectThread = onSelectChatThread,
                    onRefreshPairings = onRefreshMessagePairings,
                    onOpenContacts = { destination = DashboardDestination.TrustedContacts },
                    onOpenArchive = { destination = DashboardDestination.Archive },
                    onArchiveConversation = onArchiveConversation,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (destination == DashboardDestination.Updates) {
            UpdatesScreen(
                state = updatesState,
                onOpenUpdate = { update ->
                    onOpenUpdate(update)
                    if (update.conversationId != null) {
                        destination = if (update.conversationId == supportConversationId) {
                            DashboardDestination.Support
                        } else {
                            DashboardDestination.Messages
                        }
                    }
                },
                onRetry = onRetryUpdates,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        } else if (destination == DashboardDestination.Support && supportContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = { destination = dashboardRoot(destination.tab) },
                    modifier = Modifier.testTag("supportBackHome"),
                ) {
                    Text(stringResource(R.string.hidden_root_your_space_63050c))
                }
                supportContent(Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.Assistant && (helpWithChapterContent != null || helpContent != null)) {
            androidx.compose.runtime.CompositionLocalProvider(
                ca.weeklydeals.app.ui.help.LocalBetaSettings provides shortcutSettings,
                ca.weeklydeals.app.ui.help.LocalWorkerRoute provides { destination = DashboardDestination.Support }
            ) {
            if (helpWithChapterContent != null) {
                helpWithChapterContent(
                    { module ->
                        pendingChapterModule = module
                        destination = DashboardDestination.NextChapter
                    },
                    Modifier.fillMaxSize().padding(padding),
                )
            } else {
                helpContent?.invoke(Modifier.fillMaxSize().padding(padding))
            }
            }
        } else if (destination == DashboardDestination.LogItNow && logItNowContent != null) {
            logItNowContent(onQuickExit, Modifier.fillMaxSize().padding(padding))
        } else if (destination == DashboardDestination.PetsCard && supportCardContent != null) {
            supportCardContent(ca.weeklydeals.app.ui.supportcards.SupportCard.PETS, Modifier.fillMaxSize().padding(padding))
        } else if (destination == DashboardDestination.SubstanceCard && supportCardContent != null) {
            supportCardContent(ca.weeklydeals.app.ui.supportcards.SupportCard.SUBSTANCE, Modifier.fillMaxSize().padding(padding))
        } else if (destination == DashboardDestination.Wallet && walletContent != null) {
            walletContent({ destination = dashboardRoot(destination.tab) }, Modifier.fillMaxSize().padding(padding))
        } else if (destination == DashboardDestination.FakeCall && fakeCallContent != null) {
            fakeCallContent({ destination = dashboardRoot(destination.tab) }, Modifier.fillMaxSize().padding(padding))
        } else if (destination == DashboardDestination.Settings && settingsContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (!decoyMode && shortcutSettings != null) {
                    androidx.compose.material3.FilterChip(selected=homePreferences?.fullHome==true,
                        onClick={homeScope.launch { shortcutSettings.setFullHome(homePreferences?.fullHome != true) }},
                        label={Text(stringResource(R.string.wwf_full_home))})
                    if(wwfIntake != null) {
                        TextButton(onClick={destination=DashboardDestination.WwfCheckIn}) { Text(stringResource(R.string.wwf_intake)) }
                        if(intakeId != null) TextButton(onClick={destination=DashboardDestination.WwfContact}) { Text(stringResource(R.string.wwf_update_contact)) }
                    }
                }
                settingsContent(
                { destination = DashboardDestination.ChangePin },
                { destination = DashboardDestination.AlertCode },
                { destination = DashboardDestination.Duress },
                { destination = DashboardDestination.CoDesign },
                Modifier.weight(1f),
            )
            }
        } else if (destination == DashboardDestination.Settings && changePinContent != null) {
            SurvivorSettingsScreen(
                onChangePin = { destination = DashboardDestination.ChangePin },
                modifier = Modifier.fillMaxSize().padding(padding),
                onAlertCode = if (alertCodeContent != null) ({ destination = DashboardDestination.AlertCode }) else null,
            )
        } else if (destination == DashboardDestination.AlertCode && alertCodeContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = { destination = DashboardDestination.Settings },
                    modifier = Modifier.testTag("alertCodeBack"),
                ) {
                    Text(stringResource(R.string.hidden_root_settings_861b68))
                }
                alertCodeContent(Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.Duress && duressContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = {
                        if (returnToCoDesign) {
                            returnToCoDesign = false
                            destination = DashboardDestination.CoDesign
                        } else {
                            destination = DashboardDestination.Settings
                        }
                    },
                    modifier = Modifier.testTag("duressBack"),
                ) {
                    Text(stringResource(if (returnToCoDesign) R.string.codesign_back_to_session else R.string.hidden_root_settings_861b68))
                }
                duressContent(Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.CoDesign && coDesignContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = DashboardDestination.Settings }, modifier = Modifier.testTag("coDesignBack")) {
                    Text(stringResource(R.string.hidden_root_settings_861b68))
                }
                coDesignContent(
                    { target -> tryTargetDestination(target) != null },
                    { target ->
                        tryTargetDestination(target)?.let { dest ->
                            returnToCoDesign = true
                            destination = dest
                        }
                    },
                    Modifier.weight(1f),
                )
            }
        } else if (destination == DashboardDestination.WalkingAlone && walkingAloneContent != null) {
            walkingAloneContent(Modifier.fillMaxSize().padding(padding))
        } else if (destination == DashboardDestination.CallMeOut && callMeOutContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = dashboardRoot(destination.tab) }) { Text(stringResource(R.string.hidden_root_your_space_63050c)) }
                callMeOutContent(
                    { destination = DashboardDestination.FakeCall },
                    Modifier.weight(1f),
                )
            }
        } else if (destination == DashboardDestination.CodeWord && codeWordContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(onClick = { destination = dashboardRoot(destination.tab) }) { Text(stringResource(R.string.hidden_root_your_space_63050c)) }
                codeWordContent(Modifier.weight(1f))
            }
        } else if (destination == DashboardDestination.ChangePin && changePinContent != null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TextButton(
                    onClick = { destination = DashboardDestination.Settings },
                    modifier = Modifier.testTag("changePinBack"),
                ) {
                    Text(stringResource(R.string.hidden_root_settings_861b68))
                }
                changePinContent(Modifier.weight(1f))
            }
        } else {
            DashboardPlaceholder(
                modifier = Modifier.fillMaxSize().padding(padding),
                onBackToHome = { destination = dashboardRoot(destination.tab) },
            )
        }
    }
    }
}

@Composable
private fun DashboardPlaceholder(
    modifier: Modifier = Modifier,
    onBackToHome: () -> Unit,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.hidden_root_feature_preview_2ef2eb),
            style = MaterialTheme.typography.titleLarge,
            color = DealsGreen,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.hidden_root_this_screen_is_part_of_the_prototype_its_data_an_e873e9),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onBackToHome,
            modifier = Modifier.heightIn(min = 48.dp).testTag("dashboardBackHome"),
        ) {
            Text(stringResource(R.string.hidden_root_back_to_your_space_e083ba))
        }
    }
}

@Composable
private fun DashboardNavigation(
    selectedTab: DashboardTab,
    unreadUpdates: Int,
    onDestinationSelected: (DashboardDestination) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 6.dp),
    ) {
        DashboardTab.entries.forEach { tab ->
            val destination = when (tab) {
                DashboardTab.Home -> DashboardDestination.Home
                DashboardTab.People -> DashboardDestination.PeopleRoot
                DashboardTab.Records -> DashboardDestination.RecordsRoot
                DashboardTab.Settings -> DashboardDestination.Settings
            }
            val isSelected = tab == selectedTab
            val selectionFill by androidx.compose.animation.animateColorAsState(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                animationSpec = androidx.compose.animation.core.tween(140), label = "private tab selection",
            )
            val tint = if (isSelected) DealsGreen else DealsMuted
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics { selected = isSelected }
                    .testTag("dashboardTab${tab.name}")
                    .clickable(role = Role.Tab) {
                        onDestinationSelected(destination)
                    }
                    .background(selectionFill, RoundedCornerShape(18.dp))
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tab == DashboardTab.People && unreadUpdates > 0) {
                    BadgedBox(
                        badge = {
                            Badge(Modifier.testTag("updatesBadge")) {
                                Text(if (unreadUpdates > 9) "9+" else unreadUpdates.toString())
                            }
                        },
                    ) {
                        FeatureIcon(tab.icon, Modifier.size(24.dp), tint)
                    }
                } else {
                    FeatureIcon(tab.icon, Modifier.size(24.dp), tint)
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(tab.labelRes), color = tint, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Small original line icons matching the document, with no external image assets. */
@Composable
private fun FeatureIcon(
    icon: DashboardIcon,
    modifier: Modifier,
    color: Color = DealsGreen,
) {
    Canvas(modifier) {
        withTransform({ scale(size.width / 48f, size.height / 48f, Offset.Zero) }) {
            drawDashboardIcon(icon, color)
        }
    }
}

private fun DrawScope.drawDashboardIcon(icon: DashboardIcon, color: Color) {
    val stroke = Stroke(width = 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun path(build: Path.() -> Unit) = drawPath(Path().apply(build), color, style = stroke)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
        color, Offset(x1, y1), Offset(x2, y2), strokeWidth = 2.5f, cap = StrokeCap.Round,
    )
    fun circle(x: Float, y: Float, radius: Float) =
        drawCircle(color, radius, Offset(x, y), style = stroke)
    fun rectangle(x: Float, y: Float, width: Float, height: Float, radius: Float = 3f) =
        drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(radius), style = stroke)
    fun sparkle(x: Float, y: Float, radius: Float) = path {
        moveTo(x, y - radius)
        lineTo(x + radius * .3f, y - radius * .3f)
        lineTo(x + radius, y)
        lineTo(x + radius * .3f, y + radius * .3f)
        lineTo(x, y + radius)
        lineTo(x - radius * .3f, y + radius * .3f)
        lineTo(x - radius, y)
        lineTo(x - radius * .3f, y - radius * .3f)
        close()
    }
    when (icon) {
        DashboardIcon.Contacts -> {
            circle(24f, 12f, 6f)
            circle(9f, 17f, 4f)
            circle(39f, 17f, 4f)
            path {
                moveTo(13f, 40f); lineTo(13f, 33f)
                cubicTo(13f, 19f, 35f, 19f, 35f, 33f)
                lineTo(35f, 40f); close()
            }
            path {
                moveTo(12f, 26f); cubicTo(5f, 24f, 3f, 29f, 3f, 34f)
                lineTo(3f, 37f); lineTo(9f, 37f)
            }
            path {
                moveTo(36f, 26f); cubicTo(43f, 24f, 45f, 29f, 45f, 34f)
                lineTo(45f, 37f); lineTo(39f, 37f)
            }
        }
        DashboardIcon.Location -> {
            path {
                moveTo(24f, 44f)
                cubicTo(20f, 36f, 10f, 25f, 10f, 18f)
                cubicTo(10f, 1f, 38f, 1f, 38f, 18f)
                cubicTo(38f, 25f, 28f, 36f, 24f, 44f)
                close()
            }
            circle(24f, 18f, 5f)
        }
        DashboardIcon.Map -> {
            // A folded map with a cross for a hospital.
            path {
                moveTo(4f, 10f); lineTo(17f, 5f); lineTo(31f, 10f); lineTo(44f, 5f)
                lineTo(44f, 38f); lineTo(31f, 43f); lineTo(17f, 38f); lineTo(4f, 43f); close()
            }
            line(17f, 5f, 17f, 38f)
            line(31f, 10f, 31f, 43f)
            line(24f, 19f, 24f, 31f)
            line(18f, 25f, 30f, 25f)
        }
        DashboardIcon.Messages -> {
            path {
                moveTo(10f, 34f); cubicTo(2f, 26f, 4f, 8f, 19f, 5f)
                cubicTo(43f, 0f, 51f, 31f, 31f, 38f)
                cubicTo(24f, 41f, 19f, 38f, 17f, 37f)
                lineTo(5f, 43f); close()
            }
            listOf(16f, 24f, 32f).forEach { drawCircle(color, 1.8f, Offset(it, 22f)) }
        }
        DashboardIcon.Assistant -> {
            sparkle(18f, 19f, 12f)
            sparkle(35f, 32f, 7f)
            sparkle(23f, 41f, 3f)
        }
        DashboardIcon.Documents -> {
            path {
                moveTo(11f, 3f); lineTo(29f, 3f); lineTo(39f, 13f)
                lineTo(39f, 42f); lineTo(11f, 42f); close()
            }
            path { moveTo(29f, 3f); lineTo(29f, 13f); lineTo(39f, 13f) }
            line(17f, 21f, 31f, 21f)
            line(17f, 28f, 31f, 28f)
            line(17f, 35f, 26f, 35f)
        }
        DashboardIcon.Notes -> {
            path {
                moveTo(35f, 17f); lineTo(35f, 4f); lineTo(8f, 4f)
                lineTo(8f, 42f); lineTo(35f, 42f); lineTo(35f, 35f)
            }
            line(15f, 13f, 27f, 13f)
            line(15f, 21f, 23f, 21f)
            line(15f, 29f, 19f, 29f)
            path {
                moveTo(22f, 35f); lineTo(25f, 27f); lineTo(39f, 12f)
                cubicTo(43f, 9f, 48f, 14f, 44f, 18f)
                lineTo(30f, 33f); close()
            }
            line(37f, 15f, 41f, 19f)
        }
        DashboardIcon.Resources -> {
            path {
                moveTo(24f, 11f)
                cubicTo(18f, 6f, 10f, 6f, 4f, 9f)
                lineTo(4f, 40f); cubicTo(10f, 37f, 18f, 37f, 24f, 42f)
                cubicTo(30f, 37f, 38f, 37f, 44f, 40f)
                lineTo(44f, 9f); cubicTo(38f, 6f, 30f, 6f, 24f, 11f)
                close()
            }
            line(24f, 11f, 24f, 42f)
        }
        DashboardIcon.Support -> {
            path {
                moveTo(8f, 24f); lineTo(8f, 19f)
                cubicTo(8f, -1f, 40f, -1f, 40f, 19f)
                lineTo(40f, 24f)
            }
            rectangle(4f, 22f, 8f, 15f)
            rectangle(36f, 22f, 8f, 15f)
            path { moveTo(40f, 38f); cubicTo(40f, 45f, 29f, 43f, 25f, 43f) }
            rectangle(21f, 41f, 8f, 4f, 2f)
        }
        DashboardIcon.Home -> {
            drawPath(
                Path().apply {
                    moveTo(7f, 23f); lineTo(24f, 7f); lineTo(41f, 23f)
                    lineTo(38f, 23f); lineTo(38f, 42f); lineTo(28f, 42f)
                    lineTo(28f, 29f); lineTo(20f, 29f); lineTo(20f, 42f)
                    lineTo(10f, 42f); lineTo(10f, 23f); close()
                },
                color,
            )
        }
        DashboardIcon.Updates -> {
            path {
                moveTo(7f, 36f); lineTo(12f, 28f); lineTo(12f, 19f)
                cubicTo(12f, 4f, 36f, 4f, 36f, 19f)
                lineTo(36f, 28f); lineTo(41f, 36f); close()
            }
            path { moveTo(19f, 41f); cubicTo(21f, 45f, 27f, 45f, 29f, 41f) }
            line(24f, 4f, 24f, 7f)
        }
        DashboardIcon.Settings -> {
            path {
                moveTo(20f, 5f); lineTo(28f, 5f); lineTo(30f, 11f)
                lineTo(35f, 14f); lineTo(41f, 13f); lineTo(45f, 21f)
                lineTo(40f, 25f); lineTo(40f, 30f); lineTo(42f, 36f)
                lineTo(35f, 41f); lineTo(30f, 37f); lineTo(25f, 38f)
                lineTo(21f, 43f); lineTo(13f, 39f); lineTo(14f, 33f)
                lineTo(11f, 28f); lineTo(5f, 26f); lineTo(5f, 18f)
                lineTo(11f, 16f); lineTo(16f, 11f); close()
            }
            circle(25f, 24f, 7f)
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun DashboardPreview() {
    WeeklyDealsTheme {
        DashboardScreen(onQuickExit = {})
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun ShortDashboardPreview() {
    WeeklyDealsTheme {
        DashboardScreen(onQuickExit = {})
    }
}
