package ca.weeklydeals.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.remote.FirebaseMessageDataSource
import ca.weeklydeals.app.ui.auth.AuthCompletion
import ca.weeklydeals.app.ui.auth.AuthMode
import ca.weeklydeals.app.ui.auth.AuthScreen
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.dashboard.ChatMessageUiModel
import ca.weeklydeals.app.ui.dashboard.ChatUiState
import ca.weeklydeals.app.ui.dashboard.TrustedContactUiModel
import ca.weeklydeals.app.ui.dashboard.TrustedContactsUiState
import ca.weeklydeals.app.ui.dashboard.JournalEntryDraft
import ca.weeklydeals.app.ui.dashboard.JournalEntryUiModel
import ca.weeklydeals.app.ui.dashboard.NotesIncidentsUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {
    private var backgroundExit: (() -> Unit)? = null
    private val container by lazy { (application as WeeklyDealsApplication).container }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
                    getFirebaseMessageDataSource = { null },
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
    getFirebaseMessageDataSource: () -> FirebaseMessageDataSource? = { null },
) {
    // Private navigation deliberately is not saved or restored after process recreation.
    var screen by remember { mutableStateOf(Screen.Cover) }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(CoverTab.Home) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    var trustedContacts by remember { mutableStateOf(emptyList<TrustedContactUiModel>()) }
    var journalEntries by remember { mutableStateOf(emptyList<JournalEntryUiModel>()) }
    var chatConversationId by remember { mutableStateOf<String?>(null) }
    var chatRemoteConversationId by remember { mutableStateOf<String?>(null) }
    var chatState by remember { mutableStateOf(ChatUiState()) }
    val authUi by authViewModel.state.collectAsStateWithLifecycle()
    val signedIn by authViewModel.signedIn.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // The PIN chosen on Create Account, applied only once the account exists.
    var pendingPin by remember { mutableStateOf<String?>(null) }

    fun exitToCover() {
        query = ""
        submittedQuery = ""
        tab = CoverTab.Home
        // This mock UI stores contact entries only in memory until persistence is wired in.
        trustedContacts = emptyList()
        // Keep private journal text only for the active unlocked prototype session.
        journalEntries = emptyList()
        chatConversationId = null
        chatRemoteConversationId = null
        chatState = ChatUiState()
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
            val conversation = withContext(Dispatchers.IO) {
                repository.thread(ConversationKind.TRUSTED)
            }
            chatConversationId = conversation.id
            chatRemoteConversationId = conversation.remoteId
            val syncSource = getFirebaseMessageDataSource()
            val listener = if (conversation.remoteId != null && syncSource != null) {
                syncSource.listen(
                    remoteConversationId = conversation.remoteId,
                    localConversationId = conversation.id,
                    repository = repository,
                    scope = this,
                    onError = {
                        chatState = chatState.copy(
                            errorMessage = "New messages could not be received.",
                        )
                    },
                )
            } else {
                null
            }
            chatState = ChatUiState(
                connectionMessage = if (listener == null) {
                    "Messages are saved on this device. Live delivery needs a paired conversation."
                } else {
                    null
                },
            )
            try {
                repository.observeMessages(conversation.id).collect { messages ->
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
            } finally {
                listener?.remove()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            chatState = ChatUiState(errorMessage = "Messages could not be loaded. Please try again.")
        }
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
                Screen.Dashboard -> DashboardScreen(
                    onQuickExit = ::exitToCover,
                    chatState = chatState,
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
                    trustedContactsState = TrustedContactsUiState(contacts = trustedContacts),
                    pairingAvailable = false,
                    onSaveTrustedContact = { id, draft ->
                        val oldContact = trustedContacts.firstOrNull { it.id == id }
                        val updated = TrustedContactUiModel(
                            id = id ?: UUID.randomUUID().toString(),
                            name = draft.name,
                            phoneE164 = draft.phoneE164,
                            relationship = draft.relationship,
                            email = draft.email.takeIf(String::isNotBlank),
                            privateNote = draft.privateNote,
                            safeToStay = draft.safeToStay,
                            sosRecipient = draft.sosRecipient,
                            priority = oldContact?.priority ?: trustedContacts.size,
                            paired = oldContact?.paired ?: false,
                        )
                        trustedContacts = if (oldContact == null) {
                            trustedContacts + updated
                        } else {
                            trustedContacts.map { if (it.id == updated.id) updated else it }
                        }
                    },
                    onRemoveTrustedContact = { id ->
                        trustedContacts = trustedContacts.filterNot { it.id == id }
                    },
                    onSetSosRecipient = { id, selected ->
                        trustedContacts = trustedContacts.map {
                            if (it.id == id) it.copy(sosRecipient = selected) else it
                        }
                    },
                    notesIncidentsState = NotesIncidentsUiState(entries = journalEntries),
                    onSaveJournalEntry = { id, draft ->
                        val existing = journalEntries.firstOrNull { it.id == id }
                        val now = System.currentTimeMillis()
                        val updated = JournalEntryUiModel(
                            id = id ?: UUID.randomUUID().toString(),
                            type = existing?.type ?: draft.type,
                            title = draft.title,
                            body = draft.body,
                            createdAt = existing?.createdAt ?: now,
                            updatedAt = now,
                            shared = existing?.shared ?: false,
                        )
                        journalEntries = if (existing == null) {
                            journalEntries + updated
                        } else {
                            journalEntries.map { if (it.id == updated.id) updated else it }
                        }
                    },
                    onDeleteJournalEntry = { id ->
                        journalEntries = journalEntries.filterNot { it.id == id }
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun AppPreview() {
    val previewViewModel = remember { AuthViewModel(AuthManager(UnavailableAuthRepository)) }
    WeeklyDealsTheme { WeeklyDealsApp(authViewModel = previewViewModel) }
}
