package ca.weeklydeals.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import ca.weeklydeals.app.data.repository.DocumentRepository
import ca.weeklydeals.app.data.remote.FirebaseDocumentSharing
import ca.weeklydeals.app.ui.documents.DocumentsViewModel
import ca.weeklydeals.app.ui.documents.DocumentsScreen
import ca.weeklydeals.app.ui.documents.DocumentsUiState
import ca.weeklydeals.app.ui.archive.ArchiveViewModel
import ca.weeklydeals.app.ui.archive.ArchiveUiState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.core.AutoLock
import ca.weeklydeals.app.core.ReportTyping
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.AlertCodeSettings
import ca.weeklydeals.app.data.crypto.GateResult
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.local.entity.ConversationKind
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.notifications.InboxSource
import ca.weeklydeals.app.data.notifications.NotificationOffer
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.ResourceRepository
import ca.weeklydeals.app.data.repository.ProfileRepository
import ca.weeklydeals.app.data.deals.DealRepository
import ca.weeklydeals.app.data.deals.DemoDeals
import ca.weeklydeals.app.data.remote.ProfileSharing
import ca.weeklydeals.app.data.support.SupportGateway
import ca.weeklydeals.app.data.support.SupportStaffGateway
import ca.weeklydeals.app.data.trusted.LastSeenSharingGateway
import ca.weeklydeals.app.data.trusted.TrustedDashboardGateway
import ca.weeklydeals.app.ui.profile.ProfileViewModel
import ca.weeklydeals.app.ui.profile.ProfileUiState
import ca.weeklydeals.app.ui.resources.ResourcesViewModel
import ca.weeklydeals.app.ui.resources.ResourcesUiState
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.data.repository.NotePhotoImporter
import ca.weeklydeals.app.data.outbox.OutboxQueue
import ca.weeklydeals.app.data.remote.FirebaseMessageDataSource
import ca.weeklydeals.app.data.remote.FirebasePairingDataSource
import ca.weeklydeals.app.ui.auth.AuthCompletion
import ca.weeklydeals.app.ui.auth.AuthMode
import ca.weeklydeals.app.ui.auth.AuthScreen
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.admin.AdminRoute
import ca.weeklydeals.app.ui.location.ShareLocationRoute
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.cover.CoverStatus
import ca.weeklydeals.app.ui.cover.CoverUiState
import ca.weeklydeals.app.ui.settings.AlertCodeRoute
import ca.weeklydeals.app.ui.settings.ChangePinRoute
import ca.weeklydeals.app.ui.settings.ResetPinRoute
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.dashboard.ChatMessageUiModel
import ca.weeklydeals.app.ui.dashboard.ChatScreen
import ca.weeklydeals.app.ui.dashboard.ChatThreadUiModel
import ca.weeklydeals.app.ui.dashboard.ChatUiState
import ca.weeklydeals.app.ui.dashboard.messagingContact
import ca.weeklydeals.app.ui.dashboard.TrustedContactUiModel
import ca.weeklydeals.app.ui.dashboard.TrustedContactsUiState
import ca.weeklydeals.app.ui.securityevents.SecurityEventsViewModel
import ca.weeklydeals.app.ui.dashboard.saveTrustedContact
import ca.weeklydeals.app.ui.dashboard.NotesIncidentsUiState
import ca.weeklydeals.app.ui.dashboard.UpdatesUiState
import ca.weeklydeals.app.ui.updates.UpdatesViewModel
import ca.weeklydeals.app.ui.navigation.Landing
import ca.weeklydeals.app.ui.navigation.landingFor
import ca.weeklydeals.app.ui.support.SupportInboxScreen
import ca.weeklydeals.app.ui.support.SupportInboxUiState
import ca.weeklydeals.app.ui.support.SupportInboxViewModel
import ca.weeklydeals.app.ui.support.SupportScreen
import ca.weeklydeals.app.ui.support.SupportViewModel
import ca.weeklydeals.app.ui.trusted.LastSeenSharingCard
import ca.weeklydeals.app.ui.trusted.LastSeenSharingViewModel
import ca.weeklydeals.app.ui.trusted.TrustedDashboardScreen
import ca.weeklydeals.app.ui.trusted.TrustedDashboardUiState
import ca.weeklydeals.app.ui.trusted.TrustedDashboardViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import java.util.UUID

class MainActivity : ComponentActivity() {
    private var backgroundExit: (() -> Unit)? = null
    private val autoLock by lazy { AutoLock(lifecycleScope) }
    private val container by lazy { (application as WeeklyDealsApplication).container }
    private val notificationOffer by lazy { NotificationOffer(this) }

    // The result needs no handling: a refusal just means no deal notifications (design doc 3.2.9).
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container.startPushRegistration()
        setContent {
            val authViewModel: AuthViewModel = viewModel {
                AuthViewModel(container.authManager, container.adminMfaRepository)
            }
            WeeklyDealsTheme {
                // Keyboard edits count as activity for the auto lock (#14).
                ReportTyping(onTyping = autoLock::touch) {
                    WeeklyDealsApp(
                        authViewModel = authViewModel,
                        onPrivacyChanged = { privateScreen ->
                            if (privateScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        },
                        registerBackgroundExit = { backgroundExit = it },
                        registerAutoLock = { exit -> if (exit != null) autoLock.start(exit) else autoLock.stop() },
                        passcodeGate = container.passcodeGate,
                        onSetUpPin = container::setUpPin,
                        changePin = container::changePin,
                        verifyPassword = container.authManager::verifyPassword,
                        resetPin = container::resetForgottenPin,
                        alertCodeSettings = container.alertCodeSettings,
                        onSecretAlert = container::triggerSecretAlert,
                        onUnlock = container::unlock,
                        onLock = container::lock,
                        getMessageRepository = { container.messageRepository },
                        getContactRepository = { container.contactRepository },
                        getDealRepository = { container.dealRepository },
                        getNoteRepository = { container.noteRepository },
                        getResourceRepository = { container.resourceRepository },
                        getProfileRepository = { container.profileRepository },
                        getDocumentRepository = { container.documentRepository },
                        getDocumentSharing = { container.documentSharing },
                        getProfileSharing = { container.profileSharing },
                        getCurrentRole = { container.authManager.currentRole() },
                        getFirebaseMessageDataSource = { container.firebaseMessageDataSource },
                        getOutboxQueue = { container.outboxQueue },
                        getFirebasePairingDataSource = { container.firebasePairingDataSource },
                        getInboxSource = { container.inboxSource },
                        getSupportGateway = { container.supportGateway },
                        getSupportStaffGateway = { container.supportStaffGateway },
                        getTrustedDashboardGateway = { container.trustedDashboardGateway },
                        getLastSeenSharing = { container.lastSeenSharing },
                        onUnlockTrustedVault = container::unlockTrustedVault,
                        offerNotifications = notificationOffer::shouldOffer,
                        onNotificationOfferAnswered = { allow ->
                            notificationOffer.markOffered()
                            if (allow) notificationPermission.launch(NotificationOffer.PERMISSION)
                        },
                        shareLocationContent = { modifier ->
                            ShareLocationRoute(
                                getLocationRepository = { container.locationRepository },
                                getLiveLocationPublisher = { container.liveLocationPublisher },
                                getSosQueue = { container.sosQueue },
                                modifier = modifier,
                            )
                        },
                        adminContent = { authState, onExit, onOpenSupportInbox ->
                            AdminRoute(
                                authState = authState,
                                repository = container.adminRepository,
                                mfa = container.adminMfaRepository,
                                onExit = onExit,
                                onOpenSupportInbox = onOpenSupportInbox,
                            )
                        },
                    )
                }
            }
        }
    }

    /** Backgrounding returns to the cover and locks the database, as a quick exit does. */
    override fun onStop() {
        super.onStop()
        backgroundExit?.invoke()
        // Also covers the cover screen, where the exit above is skipped; lock() is idempotent.
        container.lock()
    }

    /** Any touch restarts the auto lock countdown (#14). */
    override fun onUserInteraction() {
        super.onUserInteraction()
        autoLock.touch()
    }
}

private enum class Screen { Cover, Login, CreateAccount, ResetPin, Dashboard, TrustedDashboard, SupportInbox, Admin }

/**
 * Accounts are real (through [authViewModel]). The Privacy PIN chosen on Create Account is not
 * kept anywhere: [onSetUpPin] has `KeyManager` wrap the database key under it (design doc 3.3.4),
 * and [passcodeGate] unwraps that key when `#` and the PIN are typed into the cover search box.
 *
 * [passcodeGate], [onSetUpPin], [onUnlock] and [onLock] come from `AppContainer`; they default to
 * null / no-ops so previews can run without a Context, in which case every code is rejected.
 *
 * Trusted and admin accounts skip the cover and the PIN gate (design doc 3.2.4): a trusted person
 * lands on their dashboard once [onUnlockTrustedVault] has opened their Keystore-keyed store, and
 * support staff land on the support inbox. Survivors are never routed off the cover.
 */
@Composable
fun WeeklyDealsApp(
    authViewModel: AuthViewModel,
    onPrivacyChanged: (Boolean) -> Unit = {},
    registerBackgroundExit: ((() -> Unit)?) -> Unit = {},
    /** Arms the auto lock with an exit while the survivor's real app is open, and disarms it with null (#14). */
    registerAutoLock: ((() -> Unit)?) -> Unit = {},
    passcodeGate: PasscodeGate? = null,
    onSetUpPin: (String) -> Unit = {},
    /** Change Passcode in the real app's Settings (#42.1); null keeps its placeholder. */
    changePin: (suspend (currentPin: String, newPin: String) -> Boolean)? = null,
    /** Account password check for a forgotten PIN (#42.2); returns the account's user ID. */
    verifyPassword: suspend (String) -> AuthResult<String> = { AuthResult.Failure(AuthError.Unknown) },
    /** Forgotten PIN reset from the cover's account settings (#42.2); null hides the entry. */
    resetPin: (suspend (uid: String, newPin: String) -> Boolean)? = null,
    /** The emergency alert code in the real app's Settings (12.1); null hides it. */
    alertCodeSettings: AlertCodeSettings? = null,
    /** The cover search saw the alert code (12.2): queue an SOS, show nothing. */
    onSecretAlert: () -> Unit = {},
    onUnlock: (ByteArray) -> Unit = {},
    onLock: () -> Unit = {},
    getMessageRepository: () -> MessageRepository? = { null },
    getContactRepository: () -> ContactRepository? = { null },
    getDealRepository: () -> DealRepository? = { null },
    getNoteRepository: () -> NoteRepository? = { null },
    getResourceRepository: () -> ResourceRepository? = { null },
    getProfileRepository: () -> ProfileRepository? = { null },
    getDocumentRepository: () -> DocumentRepository? = { null },
    getDocumentSharing: () -> FirebaseDocumentSharing? = { null },
    getProfileSharing: () -> ProfileSharing? = { null },
    getCurrentRole: suspend () -> Role? = { null },
    getFirebaseMessageDataSource: () -> FirebaseMessageDataSource? = { null },
    /** Queues outgoing chat messages until there is a connection (backlog 22.3). */
    getOutboxQueue: () -> OutboxQueue? = { null },
    getFirebasePairingDataSource: () -> FirebasePairingDataSource? = { null },
    getInboxSource: () -> InboxSource? = { null },
    getSupportGateway: () -> SupportGateway? = { null },
    getSupportStaffGateway: () -> SupportStaffGateway? = { null },
    getTrustedDashboardGateway: () -> TrustedDashboardGateway? = { null },
    getLastSeenSharing: () -> LastSeenSharingGateway? = { null },
    onUnlockTrustedVault: () -> Unit = {},
    offerNotifications: () -> Boolean = { false },
    onNotificationOfferAnswered: (allow: Boolean) -> Unit = {},
    shareLocationContent: (@Composable (Modifier) -> Unit)? = null,
    /** The admin dashboard (35.x); the third argument opens the support inbox (#34). */
    adminContent: (@Composable (authState: AuthState, onExit: () -> Unit, onOpenSupportInbox: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    // Private navigation deliberately is not saved or restored after process recreation.
    var screen by remember { mutableStateOf(Screen.Cover) }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(CoverTab.Home) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    var trustedContacts by remember { mutableStateOf(emptyList<TrustedContactUiModel>()) }
    var chatPairingsVersion by remember { mutableStateOf(0) }
    var archiveLabels by remember { mutableStateOf(emptyMap<String, String>()) }
    var chatOperationJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingDocumentUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pendingDocumentUri = uri }
    var chatConversationId by remember { mutableStateOf<String?>(null) }
    var chatRemoteConversationId by remember { mutableStateOf<String?>(null) }
    var chatState by remember { mutableStateOf(ChatUiState()) }
    var chatThreads by remember { mutableStateOf(emptyList<ChatThreadUiModel>()) }
    var selectedChatThreadId by remember { mutableStateOf<String?>(null) }
    var trustedContactsUiState by remember { mutableStateOf(TrustedContactsUiState()) }
    val authUi by authViewModel.state.collectAsStateWithLifecycle()
    val signedIn by authViewModel.signedIn.collectAsStateWithLifecycle()
    val authState by authViewModel.authState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val dealRepository = remember { getDealRepository() }
    var dealProducts by remember { mutableStateOf(DemoDeals.products) }
    var dealsUiState by remember {
        mutableStateOf(
            if (dealRepository == null) CoverUiState(message = "Sample deals")
            else CoverUiState(status = CoverStatus.Loading),
        )
    }

    fun refreshDeals() {
        if (dealRepository == null) return
        scope.launch {
            dealsUiState = CoverUiState(status = CoverStatus.Loading)
            try {
                val result = dealRepository.load()
                dealProducts = result.deals
                dealsUiState = CoverUiState(message = result.origin.label)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                dealsUiState = CoverUiState(
                    status = CoverStatus.Error,
                    message = "Please try again in a moment.",
                )
            }
        }
    }

    LaunchedEffect(dealRepository) { refreshDeals() }
    // The PIN chosen on Create Account, applied only once the account exists.
    var pendingPin by remember { mutableStateOf<String?>(null) }
    var showNotificationOffer by remember { mutableStateOf(false) }
    var viewingMessages by remember { mutableStateOf(false) }
    // The trusted dashboard's chat with one supported person is open (#10).
    var trustedChatOpen by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Sign-in and the signed-in check below may both route; only one may open the store.
    val routingLock = remember { Mutex() }

    fun exitToCover() {
        // Admin sessions never linger on a phone that looks like a deals app: Back, backgrounding,
        // Quick Exit and sign-out from the admin dashboard or the support inbox all end the
        // admin's sign-in, not only the database lock (backlog 35.5).
        if (screen == Screen.Admin || screen == Screen.SupportInbox) authViewModel.signOut()
        archiveLabels = emptyMap()
        pendingDocumentUri = null
        chatOperationJob?.cancel()
        chatOperationJob = null
        query = ""
        submittedQuery = ""
        tab = CoverTab.Home
        // Clear private UI state while the encrypted repositories are locked.
        trustedContacts = emptyList()
        trustedContactsUiState = TrustedContactsUiState()
        chatConversationId = null
        chatRemoteConversationId = null
        chatThreads = emptyList()
        selectedChatThreadId = null
        chatState = ChatUiState()
        viewingMessages = false
        trustedChatOpen = false
        screen = Screen.Cover
        authViewModel.clearMessage()
        onLock()
    }

    /**
     * Leaves the cover for [landing] (design doc 3.2.4). A trusted person's store is opened first,
     * off the main thread and never while the app is in the background (backgrounding locks it).
     * If opening fails the app simply stays on the cover, showing nothing that reveals it.
     */
    suspend fun openLanding(landing: Landing) {
        if (landing == Landing.Cover) return
        routingLock.withLock {
            if (screen != Screen.Cover) return
            if (landing == Landing.AdminDashboard) {
                // The admin dashboard checks the role and second factor before showing anything;
                // without it (previews, tests) support staff go straight to the inbox.
                screen = if (adminContent != null) Screen.Admin else Screen.SupportInbox
                return
            }
            if (landing == Landing.SupportInbox) {
                screen = Screen.SupportInbox
                return
            }
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
            // Not cancellable: a store opened here must reach the check below, which locks it
            // again if the app went to the background or left the cover meanwhile.
            val opened = withContext(NonCancellable + Dispatchers.IO) {
                runCatching { onUnlockTrustedVault() }
            }.isSuccess
            if (!opened) return
            if (screen == Screen.Cover && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                screen = Screen.TrustedDashboard
            } else {
                onLock()
            }
        }
    }

    /**
     * Runs one cover search through [passcodeGate]. While a lockout delay is running, `submit` is
     * suspended and the cover simply keeps showing its normal search UI: a visible delay or error
     * message would reveal the hidden app, so a rejected code looks exactly like a search with no
     * results.
     */
    fun onSearch() {
        val input = query.trim()
        if (PasscodeGate.CODE.matches(input)) query = ""
        scope.launch {
            val result = passcodeGate?.submit(input)
                ?: if (PasscodeGate.CODE.matches(input)) GateResult.Rejected else GateResult.Search(input)
            when (result) {
                is GateResult.Search -> submittedQuery = result.text
                // An unmatched code produces the same result as an ordinary empty search.
                GateResult.Rejected -> submittedQuery = "\u0000"
                // The alert code looks exactly like a wrong code; the SOS goes out in the background.
                GateResult.Alert -> {
                    submittedQuery = "\u0000"
                    onSecretAlert()
                }
                is GateResult.Unlocked -> {
                    // Opening the database performs the SQLCipher key derivation, which blocks.
                    // A failure here (wrong key, unreadable file) must look like any other bad
                    // code, never a crash: a crash on the cover would give the disguise away.
                    val opened = withContext(Dispatchers.IO) {
                        runCatching { onUnlock(result.key) }
                    }.isSuccess
                    if (opened) {
                        submittedQuery = ""
                        screen = Screen.Dashboard
                    } else {
                        submittedQuery = "\u0000"
                    }
                }
            }
        }
    }

    // Both the survivor dashboard and the trusted dashboard use the paired encrypted chat.
    fun chatScreenActive() = screen == Screen.Dashboard || screen == Screen.TrustedDashboard

    suspend fun refreshPairings(): List<ChatThreadUiModel> {
        val repository = getMessageRepository() ?: return emptyList()
        val pairings = requireNotNull(getFirebasePairingDataSource()) { "Pairing service unavailable" }.listPairings()
        val contacts = getContactRepository()?.observeAll()?.first().orEmpty()
        val contactsById = contacts.associateBy(ContactEntity::id)
        val threads = pairings.mapNotNull { pairing ->
            val local = withContext(Dispatchers.IO) { repository.remoteThread(pairing.conversationId) }
            if (pairing.contactId.isNotBlank() && contactsById.containsKey(pairing.contactId)) {
                getContactRepository()?.setPaired(pairing.contactId, pairing.partnerUid)
            }
            val localContact = messagingContact(pairing, contacts)
            // A trusted person sees the same "Person" label as on their dashboard cards.
            val label = if (screen == Screen.TrustedDashboard) {
                "Person · ${pairing.partnerUid.takeLast(4)}"
            } else {
                localContact?.name?.takeIf(String::isNotBlank)
                    ?: "Contact · ${pairing.partnerUid.takeLast(4)}"
            }
            archiveLabels = archiveLabels + (pairing.conversationId to label)
            if (local == null || local.archived) return@mapNotNull null
            ChatThreadUiModel(id = pairing.conversationId, label = label)
        }
        chatThreads = threads
        chatPairingsVersion += 1
        chatState = chatState.copy(threads = threads,
            unpairedContacts = contacts.filter { contact -> pairings.none { it.contactId == contact.id || it.partnerUid == contact.pairedUid } }
                .map(ContactEntity::toTrustedContactUiModel), errorMessage = null)
        val selected = threads.firstOrNull { it.id == selectedChatThreadId } ?: threads.firstOrNull()
        if (selected != null) {
            selectedChatThreadId = selected.id
            chatConversationId = selected.id
            chatRemoteConversationId = selected.id
        } else {
            val local = withContext(Dispatchers.IO) { repository.thread(ConversationKind.TRUSTED) }
            selectedChatThreadId = local.id
            chatConversationId = local.id
            chatRemoteConversationId = null
        }
        return threads
    }

    fun refreshMessagePairings() {
        if (!chatState.isRefreshingPairings && !chatState.isSending) {
            chatOperationJob = scope.launch {
                chatState = chatState.copy(isRefreshingPairings = true, canSend = false, errorMessage = null)
                try {
                    kotlinx.coroutines.withTimeout(15_000) { refreshPairings() }
                } catch (error: CancellationException) {
                    if (error !is kotlinx.coroutines.TimeoutCancellationException) throw error
                    chatState = chatState.copy(canSend = false, errorMessage = "Connections timed out. Check your connection and refresh again.")
                } catch (_: Exception) {
                    chatState = chatState.copy(canSend = false, errorMessage = "Could not verify paired contacts. Check your account and connection, then refresh.")
                } finally { chatState = chatState.copy(isRefreshingPairings = false) }
            }
        }
    }

    fun selectChatThread(id: String) {
        chatThreads.firstOrNull { it.id == id && !chatState.isSending && !chatState.isRefreshingPairings }?.let { thread ->
            selectedChatThreadId = thread.id
            chatConversationId = thread.id
            chatRemoteConversationId = thread.id
        }
    }

    /** Opens [conversationId]'s paired chat, refreshing the pairings first if the thread is new. */
    suspend fun openChatThread(conversationId: String) {
        val threads = chatThreads.takeIf { list -> list.any { it.id == conversationId } }
            ?: try {
                refreshPairings()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                chatThreads
            }
        threads.firstOrNull { it.id == conversationId }?.let { thread ->
            selectedChatThreadId = thread.id
            chatConversationId = thread.id
            chatRemoteConversationId = thread.id
        }
    }

    fun sendChatMessage(body: String) {
        val repository = getMessageRepository()
        val conversationId = chatConversationId
        // Capture the selected recipient before suspension; changing tabs must not reroute a message.
        val remoteId = chatRemoteConversationId
        val syncSource = getFirebaseMessageDataSource()
        val outbox = getOutboxQueue()
        if (repository == null || conversationId == null || remoteId == null || syncSource == null || outbox == null ||
            !chatState.canSend || chatState.isRefreshingPairings || chatState.isSending) {
            chatState = chatState.copy(
                errorMessage = "Select a verified paired contact before sending. Refresh connections if needed.",
            )
            return
        }
        chatState = chatState.copy(isSending = true, errorMessage = null)
        chatOperationJob = scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    repository.send(conversationId, body)
                }
                if (saved != null) {
                    // The outbox sends it now, or once the phone reconnects, even after Exit
                    // (backlog 22.3). It stays "awaiting server" until the chat listener sees it.
                    val queued = try {
                        withContext(Dispatchers.IO) {
                            outbox.queueMessage(saved.id, remoteId, syncSource.encrypt(remoteId, saved))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    }
                    if (!queued) {
                        withContext(Dispatchers.IO) {
                            repository.markFailed(saved.id)
                        }
                        chatState = chatState.copy(
                            isSending = false,
                            errorMessage = "Saved on this device, but it could not be sent.",
                        )
                        return@launch
                    }
                }
                chatState = chatState.copy(
                    isSending = false,
                    errorMessage = if (saved == null) {
                        "This conversation is read-only."
                    } else {
                        null
                    },
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                chatState = chatState.copy(
                    isSending = false,
                    errorMessage = "Message could not be saved. Please try again.",
                )
            }
        }
    }

    LaunchedEffect(authUi.completed) {
        when (val completed = authUi.completed) {
            is AuthCompletion.AccountCreated -> if (completed.role == Role.SURVIVOR) {
                // PBKDF2 with 600 000 rounds: keep it off the main thread.
                pendingPin?.let { pin -> withContext(Dispatchers.Default) { onSetUpPin(pin) } }
                pendingPin = null
                exitToCover()
            } else {
                // Trusted accounts have no Privacy PIN and skip the cover (design doc 3.2.4).
                pendingPin = null
                exitToCover()
                openLanding(landingFor(completed.role))
            }
            is AuthCompletion.SignedIn -> {
                exitToCover()
                openLanding(landingFor(completed.role))
            }
            null -> return@LaunchedEffect
        }
        authViewModel.completionHandled()
    }

    LaunchedEffect(screen) {
        if (!chatScreenActive()) {
            chatConversationId = null
            chatRemoteConversationId = null
            chatThreads = emptyList()
            selectedChatThreadId = null
            chatState = ChatUiState()
            return@LaunchedEffect
        }

        val repository = getMessageRepository()
        if (repository == null) {
            chatState = ChatUiState(errorMessage = "Private message storage is unavailable.")
            return@LaunchedEffect
        }

        chatState = ChatUiState(isLoading = true)
        try {
            refreshPairings()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            val local = try {
                withContext(Dispatchers.IO) { repository.thread(ConversationKind.TRUSTED) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Quick Exit closes the database before this effect is cancelled; a query caught
                // in between fails, and must not crash the cover app (design doc 3.1.1).
                chatState = ChatUiState(errorMessage = "Private message storage is unavailable.")
                return@LaunchedEffect
            }
            chatThreads = emptyList()
            selectedChatThreadId = local.id
            chatConversationId = local.id
            chatRemoteConversationId = null
            chatState = ChatUiState(
                connectionMessage = "Couldn’t load paired chats. Local messages are still available.",
            )
        }
    }

    LaunchedEffect(screen, chatConversationId, chatRemoteConversationId, chatThreads, chatPairingsVersion) {
        if (!chatScreenActive()) return@LaunchedEffect
        val repository = getMessageRepository()
        val conversationId = chatConversationId
        if (repository == null || conversationId == null) return@LaunchedEffect

        val remoteId = chatRemoteConversationId
        val syncSource = getFirebaseMessageDataSource()
        val listener = if (remoteId != null && syncSource != null) {
            syncSource.listen(
                remoteConversationId = remoteId,
                localConversationId = conversationId,
                repository = repository,
                scope = this,
                onError = {
                    chatState = chatState.copy(canSend = false, errorMessage = "Messaging connection could not be verified. Refresh connections to retry.")
                },
            )
        } else {
            null
        }
        chatState = ChatUiState(
            isLoading = true,
            threads = chatThreads,
            selectedThreadId = selectedChatThreadId,
            canSend = listener != null,
            unpairedContacts = chatState.unpairedContacts,
            errorMessage = chatState.errorMessage,
            connectionMessage = if (listener == null) {
                "No active messaging connection. Refresh connections or pair through Trusted contacts if needed. Archived conversations are read-only; open Archives to review them."
            } else {
                "Encrypted messaging is available. Sent to server confirms upload; recipient delivery/read receipts are not implemented."
            },
        )
        try {
            repository.observeMessages(conversationId).collect { messages ->
                chatState = chatState.copy(
                    messages = messages.map { message ->
                        ChatMessageUiModel(
                            id = message.id,
                            body = message.body,
                            sentAt = message.sentAt,
                            outgoing = message.outgoing,
                            status = message.status,
                        )
                    },
                    isLoading = false,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            chatState = chatState.copy(isLoading = false, errorMessage = "Messages could not be loaded. Please try again.")
        } finally {
            listener?.remove()
        }
    }

    LaunchedEffect(screen) {
        if (screen != Screen.Dashboard) {
            trustedContacts = emptyList()
            trustedContactsUiState = TrustedContactsUiState()
            return@LaunchedEffect
        }
        val repository = getContactRepository() ?: return@LaunchedEffect
        try {
            repository.observeAll().collect { contacts ->
                trustedContacts = contacts.map(ContactEntity::toTrustedContactUiModel)
                trustedContactsUiState = trustedContactsUiState.copy(contacts = trustedContacts, isLoading = false)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Same Quick Exit race as the chat fallback above: the database closed mid-query.
            trustedContactsUiState = trustedContactsUiState.copy(isLoading = false, errorMessage = "Contacts could not be loaded. Try again.")
        }
    }

    // Offered once, on the cover, after sign-in; a refusal leaves everything else working.
    LaunchedEffect(signedIn, screen) {
        if (signedIn && screen == Screen.Cover && offerNotifications()) showNotificationOffer = true
    }

    // A signed-in trusted person or support worker never stays on the cover: returning to it (after
    // backgrounding or a lock) opens their own screen again. Survivors are never routed off it.
    LaunchedEffect(signedIn, screen) {
        if (!signedIn || screen != Screen.Cover) return@LaunchedEffect
        val role = try {
            getCurrentRole()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        openLanding(landingFor(role))
    }

    DisposableEffect(screen) {
        onPrivacyChanged(screen != Screen.Cover)
        onDispose { }
    }
    DisposableEffect(Unit) {
        registerBackgroundExit {
            if (screen != Screen.Cover) exitToCover()
        }
        onDispose { registerBackgroundExit(null) }
    }
    // The survivor's real app returns to the cover after a minute with no touch or typing (#14).
    // Trusted, admin and support screens are not part of it.
    DisposableEffect(screen == Screen.Dashboard) {
        registerAutoLock(if (screen == Screen.Dashboard) ({ exitToCover() }) else null)
        onDispose { registerAutoLock(null) }
    }
    // Trusted and admin screens have no cover behind them: Back leaves the app, which locks it.
    BackHandler(
        enabled = when (screen) {
            Screen.Cover -> tab != CoverTab.Home
            Screen.TrustedDashboard, Screen.SupportInbox -> false
            else -> true
        },
    ) {
        if (screen == Screen.ResetPin) {
            screen = Screen.Cover
            tab = CoverTab.Settings
        } else {
            exitToCover()
        }
    }

    if (showNotificationOffer) {
        val answer = { allow: Boolean ->
            showNotificationOffer = false
            onNotificationOfferAnswered(allow)
        }
        AlertDialog(
            onDismissRequest = { answer(false) },
            title = { Text("Get deal alerts?") },
            text = { Text("We'll let you know when new deals are found.") },
            confirmButton = { TextButton(onClick = { answer(true) }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { answer(false) }) { Text("Not now") } },
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            when (screen) {
                Screen.Cover -> CoverScreen(
                    onClearSearch = {
                        query = ""
                        submittedQuery = ""
                    },
                    query = query,
                    submittedQuery = submittedQuery,
                    onQueryChange = { query = it },
                    onSearch = ::onSearch,
                    tab = tab,
                    onTabChange = { tab = it; query = ""; submittedQuery = "" },
                    savedIds = saved,
                    onToggleSaved = { id -> saved = if (id in saved) saved - id else saved + id },
                    onOpenAccount = { screen = Screen.CreateAccount },
                    signedIn = signedIn,
                    onSignOut = authViewModel::signOut,
                    onResetPin = if (resetPin != null) ({ screen = Screen.ResetPin }) else null,
                    uiState = dealsUiState,
                    onRetry = ::refreshDeals,
                    products = dealProducts,
                )
                Screen.ResetPin -> Column(Modifier.fillMaxSize()) {
                    TextButton(
                        onClick = {
                            screen = Screen.Cover
                            tab = CoverTab.Settings
                        },
                        modifier = Modifier.testTag("resetPinBack"),
                    ) {
                        Text("← Settings")
                    }
                    Text(
                        "Reset Privacy PIN",
                        modifier = Modifier.padding(horizontal = 24.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    ResetPinRoute(
                        verifyPassword = verifyPassword,
                        resetPin = resetPin ?: { _, _ -> false },
                        modifier = Modifier.weight(1f),
                        isAlertCode = { pin -> alertCodeSettings?.isAlertCode(pin) == true },
                    )
                }
                Screen.Login, Screen.CreateAccount -> AuthScreen(
                    mode = if (screen == Screen.Login) AuthMode.Login else AuthMode.CreateAccount,
                    onBack = ::exitToCover,
                    onSwitchMode = {
                        authViewModel.clearMessage()
                        screen = if (it == AuthMode.Login) Screen.Login else Screen.CreateAccount
                    },
                    onCreateAccount = { email, password, pin, role, inviteCode ->
                        // Only a survivor sets a Privacy PIN; a trusted sign-up must not keep one.
                        pendingPin = if (inviteCode.isBlank() && role == Role.SURVIVOR) pin else null
                        authViewModel.createAccount(email, password, inviteCode = inviteCode, role = role)
                    },
                    onLogin = authViewModel::logIn,
                    onForgotPassword = authViewModel::sendPasswordReset,
                    busy = authUi.busy,
                    message = authUi.message,
                    mfaPending = authUi.mfaPending,
                    onSubmitMfaCode = authViewModel::submitMfaCode,
                    onCancelMfa = authViewModel::cancelMfa,
                )
                Screen.Dashboard -> {
                    val journalOwner = remember {
                        object : ViewModelStoreOwner {
                            override val viewModelStore = ViewModelStore()
                        }
                    }
                    DisposableEffect(journalOwner) {
                        onDispose { journalOwner.viewModelStore.clear() }
                    }
                    val repository = remember { getNoteRepository() }
                    val journal = if (repository != null) {
                        viewModel<SecurityEventsViewModel>(viewModelStoreOwner = journalOwner) {
                            SecurityEventsViewModel(repository)
                        }
                    } else null
                    val journalState = journal?.state?.collectAsStateWithLifecycle()?.value
                        ?: NotesIncidentsUiState(errorMessage = "Unlock your private store to load entries.")
                    val resourceRepository = remember { getResourceRepository() }
                    val resources = if (resourceRepository != null) {
                        viewModel<ResourcesViewModel>(viewModelStoreOwner = journalOwner) {
                            ResourcesViewModel(resourceRepository)
                        }
                    } else null
                    val resourcesState = resources?.state?.collectAsStateWithLifecycle()?.value
                        ?: ResourcesUiState(isLoading = false, loadError = "Unlock your private store to load services.")
                    // Created with the dashboard and cleared with it, so the inbox is read only after unlock (#7).
                    val inbox = remember(signedIn) { if (signedIn) getInboxSource() else null }
                    val updates = if (inbox != null) {
                        viewModel<UpdatesViewModel>(viewModelStoreOwner = journalOwner) { UpdatesViewModel(inbox) }
                    } else null
                    val updatesState = updates?.state?.collectAsStateWithLifecycle()?.value ?: UpdatesUiState()
                    // Anonymous support (#34), kept with the survivor's other private screens.
                    val supportGateway = remember { getSupportGateway() }
                    val supportMessages = remember { getMessageRepository() }
                    val support = if (supportGateway != null && supportMessages != null) {
                        viewModel<SupportViewModel>(viewModelStoreOwner = journalOwner) {
                            SupportViewModel(supportGateway, supportMessages)
                        }
                    } else null
                    val supportState = support?.state?.collectAsStateWithLifecycle()?.value
                    // The support case id, known once the first message has opened a case; staff
                    // replies arrive as updates for it. Re-read as messages change until it is known.
                    val supportCaseId by produceState<String?>(null, support, supportState?.caseNumber, supportState?.messages) {
                        if (value != null || support == null || supportMessages == null) return@produceState
                        value = try {
                            withContext(Dispatchers.IO) { supportMessages.supportThread().remoteId }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                    }
                    LaunchedEffect(updates, chatThreads, supportCaseId) {
                        val labels = chatThreads.associate { it.id to it.label }
                        updates?.setThreadLabels(supportCaseId?.let { labels + (it to "Support") } ?: labels)
                    }
                    // Off by default (#31.3); asked only for a signed-in survivor with Firebase available.
                    val lastSeenGateway = remember(signedIn) { if (signedIn) getLastSeenSharing() else null }
                    val lastSeen = if (lastSeenGateway != null) {
                        viewModel<LastSeenSharingViewModel>(viewModelStoreOwner = journalOwner) {
                            LastSeenSharingViewModel(lastSeenGateway)
                        }
                    } else null
                    // Reading a chat clears its updates, including ones that arrive while it is open.
                    LaunchedEffect(updates, viewingMessages, chatRemoteConversationId) {
                        updates?.setOpenConversation(chatRemoteConversationId.takeIf { viewingMessages })
                    }
                    val profileRepository = remember { getProfileRepository() }
                    val profile = if (profileRepository != null) {
                        viewModel<ProfileViewModel>(viewModelStoreOwner = journalOwner) {
                            ProfileViewModel(profileRepository, getProfileSharing(), getCurrentRole)
                        }
                    } else null
                    val profileState = profile?.state?.collectAsStateWithLifecycle()?.value
                        ?: ProfileUiState(loading = false, error = "Unlock your private store to load your profile.")
                    val context = LocalContext.current.applicationContext
                    val documentRepository = remember { getDocumentRepository() }
                    val documentModel = if (documentRepository != null) {
                        viewModel<DocumentsViewModel>(viewModelStoreOwner = journalOwner) {
                            DocumentsViewModel(context, documentRepository, getDocumentSharing(), getCurrentRole)
                        }
                    } else null
                    val documentsState = documentModel?.state?.collectAsStateWithLifecycle()?.value ?: DocumentsUiState()
                    val archiveRepository = remember { getMessageRepository() }
                    val archiveModel = if (archiveRepository != null) {
                        viewModel<ArchiveViewModel>(viewModelStoreOwner = journalOwner) { ArchiveViewModel(archiveRepository) }
                    } else null
                    val archiveState = archiveModel?.state?.collectAsStateWithLifecycle()?.value ?: ArchiveUiState()
                    DashboardScreen(
                    startInDocuments = pendingDocumentUri != null,
                    documentsState = documentsState,
                    pendingDocumentUri = pendingDocumentUri,
                    onPickDocument = { photo -> documentPicker.launch(if (photo) arrayOf("image/*") else arrayOf("*/*")) },
                    onImportDocument = { uri, category, sensitive -> documentModel?.import(uri, category, sensitive) { pendingDocumentUri = null } },
                    onCreateDocumentInvite = { documentModel?.createInvite() },
                    onAcceptDocumentInvite = { documentModel?.acceptInvite(it) },
                    onRefreshDocuments = { documentModel?.refresh() },
                    onShareDocument = { id, case -> documentModel?.share(id, case) },
                    onRevokeDocument = { documentModel?.revoke(it) },
                    onPreviewDocument = { documentModel?.preview(it) },
                    onPreviewSharedDocument = { documentModel?.previewShared(it) },
                    onCloseDocumentPreview = { documentModel?.closePreview() },
                    archiveState = archiveState,
                    archiveLabels = archiveLabels,
                    onOpenArchive = { archiveModel?.open(it) },
                    onCloseArchive = { archiveModel?.close() },
                    onDeleteArchive = { archiveModel?.delete(it) },
                    onArchiveConversation = {
                        val id = chatConversationId
                        val messages = getMessageRepository()
                        if (id != null && messages != null && !chatState.isSending && !chatState.isRefreshingPairings) {
                            chatOperationJob = scope.launch {
                                try {
                                    messages.archive(id)
                                    chatThreads = chatThreads.filterNot { it.id == id }
                                    val next = chatThreads.firstOrNull()
                                    val nextId = next?.id ?: messages.thread(ConversationKind.TRUSTED).id
                                    selectedChatThreadId = nextId
                                    chatConversationId = nextId
                                    chatRemoteConversationId = next?.id
                                    chatPairingsVersion++
                                    chatState = chatState.copy(threads = chatThreads, selectedThreadId = nextId)
                                } catch (error: CancellationException) { throw error }
                                catch (_: Exception) { chatState = chatState.copy(errorMessage = "Conversation could not be archived. Try again.") }
                            }
                        }
                    },
                    profileState = profileState,
                    onSaveProfile = { profile?.save(it) },
                    onReloadProfile = { profile?.reload() },
                    onRetryProfileSharing = { profile?.retryPublish() },
                    resourcesState = resourcesState,
                    onRefreshResources = { resources?.refresh() },
                    onRetryResources = { resources?.retry() },
                    onQuickExit = ::exitToCover,
                    onRefreshMessagePairings = ::refreshMessagePairings,
                    chatState = chatState,
                    onSelectChatThread = ::selectChatThread,
                    onSendChatMessage = ::sendChatMessage,
                    trustedContactsState = trustedContactsUiState.copy(contacts = trustedContacts),
                    pairingAvailable = signedIn && getFirebasePairingDataSource() != null,
                    onRetryTrustedContacts = {
                        scope.launch {
                            trustedContactsUiState = trustedContactsUiState.copy(isLoading = true, errorMessage = null)
                            try {
                                refreshPairings()
                                trustedContactsUiState = trustedContactsUiState.copy(isLoading = false)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isLoading = false,
                                    errorMessage = "Could not refresh trusted contacts. Check Firebase and try again.",
                                )
                            }
                        }
                    },
                    onSaveTrustedContact = { id, draft ->
                        val contacts = getContactRepository()
                        if (contacts == null) {
                            trustedContactsUiState = trustedContactsUiState.copy(
                                errorMessage = "Private contact storage is unavailable.",
                            )
                        } else if (!trustedContactsUiState.isSaving) scope.launch {
                            trustedContactsUiState = trustedContactsUiState.copy(isSaving = true, errorMessage = null)
                            try {
                                saveTrustedContact(contacts, id, draft)
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = null,
                                    saveRevision = trustedContactsUiState.saveRevision + 1)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    errorMessage = "Contact could not be saved. Check the name, relationship, phone and optional email, then try again.",
                                )
                            } finally {
                                trustedContactsUiState = trustedContactsUiState.copy(isSaving = false)
                            }
                        }
                    },
                    onRemoveTrustedContact = { id ->
                        val contacts = getContactRepository()
                        scope.launch {
                            try {
                                checkNotNull(contacts) { "Private storage unavailable" }.remove(id)
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = null)
                            } catch (error: CancellationException) { throw error }
                            catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = "Contact could not be removed. Try again.")
                            }
                        }
                    },
                    onSetSosRecipient = { id, selected ->
                        val contacts = getContactRepository()
                        if (contacts != null) scope.launch {
                            try {
                                contacts.get(id)?.let { contacts.update(it.copy(sosRecipient = selected)) }
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = null)
                            } catch (error: CancellationException) { throw error }
                            catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = "SOS selection could not be saved. Try again.")
                            }
                        }
                    },
                    onInviteTrustedContact = { id ->
                        scope.launch {
                            trustedContactsUiState = trustedContactsUiState.copy(
                                isPairingBusy = true,
                                pairingErrorMessage = null,
                                pairingMessage = null,
                                inviteCode = null,
                            )
                            try {
                                val code = getFirebasePairingDataSource()?.createInvite(id)
                                    ?: error("Firebase pairing is unavailable.")
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    inviteCode = code,
                                    pairingMessage = "Invite ready. Share the code with ${trustedContacts.firstOrNull { it.id == id }?.name ?: "your contact"}.",
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingErrorMessage = "Could not create an invite. Check your connection and account role.",
                                )
                            }
                        }
                    },
                    onRefreshTrustedContactPairings = {
                        scope.launch {
                            trustedContactsUiState = trustedContactsUiState.copy(
                                isPairingBusy = true,
                                pairingErrorMessage = null,
                                pairingMessage = null,
                            )
                            try {
                                refreshPairings()
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingMessage = "Connections refreshed.",
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingErrorMessage = "Could not refresh connections. Check your connection and try again.",
                                )
                            }
                        }
                    },
                    onAcceptTrustedContactInvite = { code ->
                        scope.launch {
                            trustedContactsUiState = trustedContactsUiState.copy(
                                isPairingBusy = true,
                                pairingErrorMessage = null,
                                pairingMessage = null,
                                inviteCode = null,
                            )
                            try {
                                getFirebasePairingDataSource()?.acceptInvite(code)
                                    ?: error("Firebase pairing is unavailable.")
                                refreshPairings()
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingMessage = "Connected. Open Messages to chat securely.",
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingErrorMessage = "Could not connect. Check the code and your connection.",
                                )
                            }
                        }
                    },
                    shareLocationContent = shareLocationContent,
                    changePinContent = changePin?.let { change ->
                        { modifier ->
                            ChangePinRoute(
                                changePin = change,
                                modifier = modifier,
                                isAlertCode = { pin -> alertCodeSettings?.isAlertCode(pin) == true },
                            )
                        }
                    },
                    alertCodeContent = alertCodeSettings?.let { settings ->
                        { modifier -> AlertCodeRoute(settings = settings, modifier = modifier) }
                    },
                    notesIncidentsState = journalState,
                    onRetryNotes = { journal?.retry() },
                    onSaveJournalEntry = { id, draft ->
                        journal?.saveEntry(id, draft) { selection ->
                            NotePhotoImporter.read(context.contentResolver, selection.id, selection.uri)
                        }
                    },
                    onDeleteJournalEntry = { id -> journal?.deleteEntry(id) },
                    onViewJournalPhoto = { id -> journal?.openPhoto(id) },
                    onDismissJournalPhoto = { journal?.closePhotoPreview() },
                    updatesState = updatesState,
                    onRetryUpdates = { updates?.retry() },
                    onViewingMessagesChanged = { viewingMessages = it },
                    onOpenUpdate = { update ->
                        updates?.markRead(update.id)
                        val conversationId = update.conversationId
                        // A support reply opens Support (DashboardScreen does that), not a paired chat.
                        if (conversationId != null && conversationId != supportCaseId) scope.launch {
                            // The thread may be new since the last refresh.
                            openChatThread(conversationId)
                        }
                    },
                    supportConversationId = supportCaseId,
                    supportContent = { modifier ->
                        if (support != null && supportState != null) {
                            SupportScreen(
                                state = supportState,
                                onToggleAnonymous = support::setAnonymous,
                                onNameChange = support::setDisplayName,
                                onSend = support::send,
                                modifier = modifier,
                            )
                        } else {
                            Text(
                                "Support isn't available right now.",
                                modifier = modifier.padding(24.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    },
                    lastSeenSharingCard = if (lastSeen != null) {
                        {
                            val lastSeenState by lastSeen.state.collectAsStateWithLifecycle()
                            LastSeenSharingCard(state = lastSeenState, onToggle = lastSeen::setEnabled)
                        }
                    } else null,
                )
                }
                Screen.TrustedDashboard -> {
                    // Cleared on leaving, so nothing about the people supported outlives the screen.
                    val trustedOwner = remember {
                        object : ViewModelStoreOwner {
                            override val viewModelStore = ViewModelStore()
                        }
                    }
                    DisposableEffect(trustedOwner) {
                        onDispose { trustedOwner.viewModelStore.clear() }
                    }
                    val gateway = remember { getTrustedDashboardGateway() }
                    val dashboard = if (gateway != null) {
                        viewModel<TrustedDashboardViewModel>(viewModelStoreOwner = trustedOwner) {
                            TrustedDashboardViewModel(gateway)
                        }
                    } else null
                    val dashboardState = dashboard?.state?.collectAsStateWithLifecycle()?.value
                        ?: TrustedDashboardUiState(
                            loading = false,
                            error = "The people you support can't be loaded right now.",
                        )
                    if (trustedChatOpen) {
                        BackHandler { trustedChatOpen = false }
                        Column(Modifier.fillMaxSize()) {
                            TextButton(
                                onClick = { trustedChatOpen = false },
                                modifier = Modifier.testTag("trustedChatBack"),
                            ) {
                                Text("← People you support")
                            }
                            ChatScreen(
                                state = chatState,
                                onSendMessage = ::sendChatMessage,
                                onSelectThread = ::selectChatThread,
                                onRefreshPairings = ::refreshMessagePairings,
                                onOpenContacts = { trustedChatOpen = false },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        TrustedDashboardScreen(
                            state = dashboardState,
                            onRefresh = { dashboard?.refresh() },
                            onSelectPerson = { dashboard?.selectPerson(it) },
                            onBack = { dashboard?.clearSelection() },
                            onOpenMessages = { conversationId ->
                                selectedChatThreadId = conversationId
                                trustedChatOpen = true
                                scope.launch { openChatThread(conversationId) }
                            },
                            onSignOut = {
                                authViewModel.signOut()
                                exitToCover()
                            },
                        )
                    }
                }
                Screen.SupportInbox -> {
                    val inboxOwner = remember {
                        object : ViewModelStoreOwner {
                            override val viewModelStore = ViewModelStore()
                        }
                    }
                    DisposableEffect(inboxOwner) {
                        onDispose { inboxOwner.viewModelStore.clear() }
                    }
                    val gateway = remember { getSupportStaffGateway() }
                    val inbox = if (gateway != null) {
                        viewModel<SupportInboxViewModel>(viewModelStoreOwner = inboxOwner) {
                            SupportInboxViewModel(gateway)
                        }
                    } else null
                    val inboxState = inbox?.state?.collectAsStateWithLifecycle()?.value
                        ?: SupportInboxUiState(isLoading = false, errorMessage = "The support inbox isn't available right now.")
                    var documentsOpen by remember { mutableStateOf(false) }
                    val documentContext = LocalContext.current.applicationContext
                    val documentSharing = remember { getDocumentSharing() }
                    // Staff have no private vault: a null repository keeps the view model in admin-only mode.
                    val documents = if (documentSharing != null) {
                        viewModel<DocumentsViewModel>(viewModelStoreOwner = inboxOwner) {
                            DocumentsViewModel(documentContext, null, documentSharing, getCurrentRole)
                        }
                    } else null
                    val documentsState = documents?.state?.collectAsStateWithLifecycle()?.value
                        ?: DocumentsUiState(role = Role.ADMIN, error = "Document sharing is unavailable.")
                    BackHandler(enabled = !documentsOpen && inboxState.selectedCaseId != null) { inbox?.closeCase() }
                    BackHandler(enabled = documentsOpen) {
                        if (documentsState.preview != null) documents?.closePreview() else documentsOpen = false
                    }
                    Column(Modifier.fillMaxSize()) {
                        if (adminContent != null && !documentsOpen) {
                            TextButton(
                                onClick = { screen = Screen.Admin },
                                modifier = Modifier.testTag("staffAdminDashboard"),
                            ) {
                                Text("← Admin dashboard")
                            }
                        }
                        TextButton(
                            onClick = {
                                documents?.closePreview()
                                documentsOpen = !documentsOpen
                            },
                            modifier = Modifier.testTag("staffDocuments"),
                        ) {
                            Text(if (documentsOpen) "← Support inbox" else "Shared documents")
                        }
                        if (documentsOpen) {
                            DocumentsScreen(
                                state = documentsState,
                                pendingUri = null,
                                onPick = {},
                                onImport = { _, _, _ -> },
                                onCreateInvite = {},
                                onAcceptInvite = { documents?.acceptInvite(it) },
                                onRefresh = { documents?.refresh() },
                                onShare = { _, _ -> },
                                onRevoke = {},
                                onPreview = {},
                                onPreviewShared = { documents?.previewShared(it) },
                                onClosePreview = { documents?.closePreview() },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            SupportInboxScreen(
                                state = inboxState,
                                onSelectCase = { inbox?.select(it) },
                                onBack = { inbox?.closeCase() },
                                onReply = { inbox?.reply(it) },
                                // exitToCover signs support staff out (backlog 35.5).
                                onSignOut = ::exitToCover,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Screen.Admin -> adminContent?.invoke(authState, ::exitToCover) {
                    screen = Screen.SupportInbox
                }
            }
        }
    }
}

private fun ContactEntity.toTrustedContactUiModel(): TrustedContactUiModel = TrustedContactUiModel(
    id = id,
    name = name,
    phoneE164 = phoneE164,
    relationship = relationship,
    email = email,
    privateNote = privateNote,
    safeToStay = safeToStay,
    sosRecipient = sosRecipient,
    priority = priority,
    paired = pairedUid != null,
)

@Preview(showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun AppPreview() {
    val previewViewModel = remember { AuthViewModel(AuthManager(UnavailableAuthRepository)) }
    WeeklyDealsTheme { WeeklyDealsApp(authViewModel = previewViewModel) }
}
