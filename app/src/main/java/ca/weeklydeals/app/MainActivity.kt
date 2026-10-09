package ca.weeklydeals.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.GateResult
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.local.entity.ConversationKind
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.notifications.InboxSource
import ca.weeklydeals.app.data.notifications.NotificationOffer
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.ResourceRepository
import ca.weeklydeals.app.ui.resources.ResourcesViewModel
import ca.weeklydeals.app.ui.resources.ResourcesUiState
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.data.remote.FirebaseMessageDataSource
import ca.weeklydeals.app.data.remote.FirebasePairingDataSource
import ca.weeklydeals.app.ui.auth.AuthCompletion
import ca.weeklydeals.app.ui.auth.AuthMode
import ca.weeklydeals.app.ui.auth.AuthScreen
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.dashboard.ChatMessageUiModel
import ca.weeklydeals.app.ui.dashboard.ChatThreadUiModel
import ca.weeklydeals.app.ui.dashboard.ChatUiState
import ca.weeklydeals.app.ui.dashboard.TrustedContactUiModel
import ca.weeklydeals.app.ui.dashboard.TrustedContactsUiState
import ca.weeklydeals.app.ui.securityevents.SecurityEventsViewModel
import ca.weeklydeals.app.ui.dashboard.NotesIncidentsUiState
import ca.weeklydeals.app.ui.dashboard.UpdatesUiState
import ca.weeklydeals.app.ui.updates.UpdatesViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import java.util.UUID

class MainActivity : ComponentActivity() {
    private var backgroundExit: (() -> Unit)? = null
    private val container by lazy { (application as WeeklyDealsApplication).container }
    private val notificationOffer by lazy { NotificationOffer(this) }

    // The result needs no handling: a refusal just means no deal notifications (design doc 3.2.9).
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container.startPushRegistration()
        setContent {
            val authViewModel: AuthViewModel = viewModel { AuthViewModel(container.authManager) }
            WeeklyDealsTheme {
                WeeklyDealsApp(
                    authViewModel = authViewModel,
                    onPrivacyChanged = { privateScreen ->
                        if (privateScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    },
                    registerBackgroundExit = { backgroundExit = it },
                    passcodeGate = container.passcodeGate,
                    onSetUpPin = container::setUpPin,
                    onUnlock = container::unlock,
                    onLock = container::lock,
                    getMessageRepository = { container.messageRepository },
                    getContactRepository = { container.contactRepository },
                    getNoteRepository = { container.noteRepository },
                    getResourceRepository = { container.resourceRepository },
                    getFirebaseMessageDataSource = { container.firebaseMessageDataSource },
                    getFirebasePairingDataSource = { container.firebasePairingDataSource },
                    getInboxSource = { container.inboxSource },
                    offerNotifications = notificationOffer::shouldOffer,
                    onNotificationOfferAnswered = { allow ->
                        notificationOffer.markOffered()
                        if (allow) notificationPermission.launch(NotificationOffer.PERMISSION)
                    },
                )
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
}

private enum class Screen { Cover, Login, CreateAccount, Dashboard }

/**
 * Accounts are real (through [authViewModel]). The Privacy PIN chosen on Create Account is not
 * kept anywhere: [onSetUpPin] has `KeyManager` wrap the database key under it (design doc 3.3.4),
 * and [passcodeGate] unwraps that key when `#` and the PIN are typed into the cover search box.
 *
 * [passcodeGate], [onSetUpPin], [onUnlock] and [onLock] come from `AppContainer`; they default to
 * null / no-ops so previews can run without a Context, in which case every code is rejected.
 */
@Composable
fun WeeklyDealsApp(
    authViewModel: AuthViewModel,
    onPrivacyChanged: (Boolean) -> Unit = {},
    registerBackgroundExit: ((() -> Unit)?) -> Unit = {},
    passcodeGate: PasscodeGate? = null,
    onSetUpPin: (String) -> Unit = {},
    onUnlock: (ByteArray) -> Unit = {},
    onLock: () -> Unit = {},
    getMessageRepository: () -> MessageRepository? = { null },
    getContactRepository: () -> ContactRepository? = { null },
    getNoteRepository: () -> NoteRepository? = { null },
    getResourceRepository: () -> ResourceRepository? = { null },
    getFirebaseMessageDataSource: () -> FirebaseMessageDataSource? = { null },
    getFirebasePairingDataSource: () -> FirebasePairingDataSource? = { null },
    getInboxSource: () -> InboxSource? = { null },
    offerNotifications: () -> Boolean = { false },
    onNotificationOfferAnswered: (allow: Boolean) -> Unit = {},
) {
    // Private navigation deliberately is not saved or restored after process recreation.
    var screen by remember { mutableStateOf(Screen.Cover) }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(CoverTab.Home) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    var trustedContacts by remember { mutableStateOf(emptyList<TrustedContactUiModel>()) }
    var chatConversationId by remember { mutableStateOf<String?>(null) }
    var chatRemoteConversationId by remember { mutableStateOf<String?>(null) }
    var chatState by remember { mutableStateOf(ChatUiState()) }
    var chatThreads by remember { mutableStateOf(emptyList<ChatThreadUiModel>()) }
    var selectedChatThreadId by remember { mutableStateOf<String?>(null) }
    var trustedContactsUiState by remember { mutableStateOf(TrustedContactsUiState()) }
    val authUi by authViewModel.state.collectAsStateWithLifecycle()
    val signedIn by authViewModel.signedIn.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // The PIN chosen on Create Account, applied only once the account exists.
    var pendingPin by remember { mutableStateOf<String?>(null) }
    var showNotificationOffer by remember { mutableStateOf(false) }
    var viewingMessages by remember { mutableStateOf(false) }

    fun exitToCover() {
        query = ""
        submittedQuery = ""
        tab = CoverTab.Home
        // This mock UI stores contact entries only in memory until persistence is wired in.
        trustedContacts = emptyList()
        trustedContactsUiState = TrustedContactsUiState()
        chatConversationId = null
        chatRemoteConversationId = null
        chatThreads = emptyList()
        selectedChatThreadId = null
        chatState = ChatUiState()
        viewingMessages = false
        screen = Screen.Cover
        authViewModel.clearMessage()
        onLock()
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

    suspend fun refreshPairings(): List<ChatThreadUiModel> {
        val repository = getMessageRepository() ?: return emptyList()
        val pairings = getFirebasePairingDataSource()?.listPairings().orEmpty()
        val contacts = getContactRepository()?.observeAll()?.first().orEmpty()
        val contactsById = contacts.associateBy(ContactEntity::id)
        val threads = pairings.map { pairing ->
            withContext(Dispatchers.IO) { repository.remoteThread(pairing.conversationId) }
            if (pairing.contactId.isNotBlank() && contactsById.containsKey(pairing.contactId)) {
                getContactRepository()?.setPaired(pairing.contactId, pairing.partnerUid)
            }
            val localContact = contactsById[pairing.contactId]
            val label = localContact?.name?.takeIf(String::isNotBlank)
                ?: "Contact · ${pairing.partnerUid.takeLast(4)}"
            ChatThreadUiModel(id = pairing.conversationId, label = label)
        }
        chatThreads = threads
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

    LaunchedEffect(authUi.completed) {
        when (authUi.completed) {
            AuthCompletion.AccountCreated -> {
                // PBKDF2 with 600 000 rounds: keep it off the main thread.
                pendingPin?.let { pin -> withContext(Dispatchers.Default) { onSetUpPin(pin) } }
                pendingPin = null
                exitToCover()
            }
            is AuthCompletion.SignedIn -> exitToCover()
            null -> return@LaunchedEffect
        }
        authViewModel.completionHandled()
    }

    LaunchedEffect(screen) {
        if (screen != Screen.Dashboard) {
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
            val local = withContext(Dispatchers.IO) { repository.thread(ConversationKind.TRUSTED) }
            chatThreads = emptyList()
            selectedChatThreadId = local.id
            chatConversationId = local.id
            chatRemoteConversationId = null
            chatState = ChatUiState(
                connectionMessage = "Couldn’t load paired chats. Local messages are still available.",
            )
        }
    }

    LaunchedEffect(screen, chatConversationId, chatRemoteConversationId) {
        if (screen != Screen.Dashboard) return@LaunchedEffect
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
                    chatState = chatState.copy(errorMessage = "New messages could not be received.")
                },
            )
        } else {
            null
        }
        chatState = ChatUiState(
            isLoading = true,
            threads = chatThreads,
            selectedThreadId = selectedChatThreadId,
            connectionMessage = if (listener == null) {
                "Pair with a trusted contact to deliver messages to their device."
            } else {
                null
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
        repository.observeAll().collect { contacts ->
            trustedContacts = contacts.map(ContactEntity::toTrustedContactUiModel)
            trustedContactsUiState = trustedContactsUiState.copy(contacts = trustedContacts, isLoading = false)
        }
    }

    // Offered once, on the cover, after sign-in; a refusal leaves everything else working.
    LaunchedEffect(signedIn, screen) {
        if (signedIn && screen == Screen.Cover && offerNotifications()) showNotificationOffer = true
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
    BackHandler(enabled = screen != Screen.Cover || tab != CoverTab.Home) { exitToCover() }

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
                )
                Screen.Login, Screen.CreateAccount -> AuthScreen(
                    mode = if (screen == Screen.Login) AuthMode.Login else AuthMode.CreateAccount,
                    onBack = ::exitToCover,
                    onSwitchMode = {
                        authViewModel.clearMessage()
                        screen = if (it == AuthMode.Login) Screen.Login else Screen.CreateAccount
                    },
                    onCreateAccount = { email, password, pin ->
                        pendingPin = pin
                        authViewModel.createAccount(email, password)
                    },
                    onLogin = authViewModel::logIn,
                    onForgotPassword = authViewModel::sendPasswordReset,
                    busy = authUi.busy,
                    message = authUi.message,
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
                    LaunchedEffect(updates, chatThreads) {
                        updates?.setThreadLabels(chatThreads.associate { it.id to it.label })
                    }
                    // Reading a chat clears its updates, including ones that arrive while it is open.
                    LaunchedEffect(updates, viewingMessages, chatRemoteConversationId) {
                        updates?.setOpenConversation(chatRemoteConversationId.takeIf { viewingMessages })
                    }
                    DashboardScreen(
                    resourcesState = resourcesState,
                    onRefreshResources = { resources?.refresh() },
                    onRetryResources = { resources?.retry() },
                    onQuickExit = ::exitToCover,
                    chatState = chatState,
                    onSelectChatThread = { id ->
                        chatThreads.firstOrNull { it.id == id }?.let { thread ->
                            selectedChatThreadId = thread.id
                            chatConversationId = thread.id
                            chatRemoteConversationId = thread.id
                        }
                    },
                    onSendChatMessage = { body ->
                        val repository = getMessageRepository()
                        val conversationId = chatConversationId
                        if (repository == null || conversationId == null) {
                            chatState = chatState.copy(
                                errorMessage = "Private message storage is unavailable.",
                            )
                        } else {
                            chatState = chatState.copy(isSending = true, errorMessage = null)
                            scope.launch {
                                try {
                                    val saved = withContext(Dispatchers.IO) {
                                        repository.send(conversationId, body)
                                    }
                                    val remoteId = chatRemoteConversationId
                                    val syncSource = getFirebaseMessageDataSource()
                                    if (saved != null && remoteId != null && syncSource != null) {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                syncSource.send(remoteId, saved)
                                                repository.markSent(saved.id)
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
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
                    },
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
                        } else scope.launch {
                            try {
                                val old = id?.let { contacts.get(it) }
                                if (old == null) {
                                    contacts.add(
                                        name = draft.name,
                                        phoneE164 = draft.phoneE164,
                                        relationship = draft.relationship,
                                        email = draft.email.takeIf(String::isNotBlank),
                                        privateNote = draft.privateNote,
                                        safeToStay = draft.safeToStay,
                                    )
                                } else {
                                    contacts.update(
                                        old.copy(
                                            name = draft.name,
                                            phoneE164 = draft.phoneE164,
                                            relationship = draft.relationship,
                                            email = draft.email.takeIf(String::isNotBlank),
                                            privateNote = draft.privateNote,
                                            safeToStay = draft.safeToStay,
                                            sosRecipient = draft.sosRecipient,
                                        ),
                                    )
                                }
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = null)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    errorMessage = "Contact could not be saved. Check the phone number and try again.",
                                )
                            }
                        }
                    },
                    onRemoveTrustedContact = { id ->
                        val contacts = getContactRepository()
                        if (contacts != null) scope.launch { contacts.remove(id) }
                    },
                    onSetSosRecipient = { id, selected ->
                        val contacts = getContactRepository()
                        if (contacts != null) scope.launch {
                            contacts.get(id)?.let { contacts.update(it.copy(sosRecipient = selected)) }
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
                    notesIncidentsState = journalState,
                    onRetryNotes = { journal?.retry() },
                    onSaveJournalEntry = { id, draft -> journal?.saveEntry(id, draft) },
                    onDeleteJournalEntry = { id -> journal?.deleteEntry(id) },
                    updatesState = updatesState,
                    onRetryUpdates = { updates?.retry() },
                    onViewingMessagesChanged = { viewingMessages = it },
                    onOpenUpdate = { update ->
                        updates?.markRead(update.id)
                        val conversationId = update.conversationId
                        if (conversationId != null) scope.launch {
                            // The thread may be new since the last refresh.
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
                    },
                )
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
