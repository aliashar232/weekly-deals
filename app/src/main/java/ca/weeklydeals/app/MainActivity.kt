package ca.weeklydeals.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import ca.weeklydeals.app.data.repository.DocumentRepository
import ca.weeklydeals.app.data.remote.FirebaseDocumentSharing
import ca.weeklydeals.app.ui.documents.DocumentsViewModel
import ca.weeklydeals.app.ui.documents.DocumentsScreen
import ca.weeklydeals.app.ui.documents.DocumentsUiState
import ca.weeklydeals.app.ui.archive.ArchiveViewModel
import ca.weeklydeals.app.ui.archive.ArchiveUiState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.core.AutoLock
import ca.weeklydeals.app.core.eraseCloudThenLocal
import ca.weeklydeals.app.core.runLocalErase
import ca.weeklydeals.app.core.runPrivateUnlock
import ca.weeklydeals.app.core.ReportTyping
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.AlertCodeSettings
import ca.weeklydeals.app.data.crypto.DuressSettings
import ca.weeklydeals.app.ui.settings.DuressRoute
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
import ca.weeklydeals.app.data.cart.AmazonLinks
import ca.weeklydeals.app.data.cart.CartRepository
import ca.weeklydeals.app.data.cart.CheckoutSession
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
import ca.weeklydeals.app.ui.components.DictationViewModel
import ca.weeklydeals.app.ui.components.LocalDictation
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.admin.AdminRoute
import ca.weeklydeals.app.ui.location.ShareLocationRoute
import ca.weeklydeals.app.ui.cover.CartViewModel
import ca.weeklydeals.app.ui.cover.CheckoutScreen
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.cover.CoverStatus
import ca.weeklydeals.app.ui.cover.CoverUiState
import ca.weeklydeals.app.ui.settings.AlertCodeRoute
import ca.weeklydeals.app.ui.settings.ChangePinRoute
import ca.weeklydeals.app.ui.settings.ResetPinRoute
import ca.weeklydeals.app.ui.settings.PrivateSettingsNavigation
import ca.weeklydeals.app.ui.settings.HiddenAppLocale
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.data.settings.PrivateSettingsState
import ca.weeklydeals.app.data.settings.HiddenAppLanguage
import ca.weeklydeals.app.data.repository.UnlockHistoryRepository
import ca.weeklydeals.app.data.sound.ListeningFeature
import ca.weeklydeals.app.data.sound.ListeningStatus
import ca.weeklydeals.app.data.sound.SoundAlertService
import ca.weeklydeals.app.data.sound.SoundAlertState
import ca.weeklydeals.app.ui.alerts.AlertCountdownScreen
import ca.weeklydeals.app.data.fakecall.FakeCallScheduler
import ca.weeklydeals.app.ui.fakecall.FakeCallRoute
import ca.weeklydeals.app.ui.fakecall.FakeCallViewModel
import ca.weeklydeals.app.ui.fakecall.canUseFullScreenCalls
import ca.weeklydeals.app.ui.wallet.WalletScreen
import ca.weeklydeals.app.ui.wallet.WalletViewModel
import ca.weeklydeals.app.ui.wallet.InMemorySandboxWalletGateway
import ca.weeklydeals.app.ui.wallet.WalletGateway
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.ui.dashboard.ChatExpiryOption
import kotlinx.coroutines.flow.StateFlow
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
        // A checkout the app was killed during must not leave an Amazon session behind (#55).
        runCatching { container.checkoutSession.clearIfLeftOpen() }
        // A private resource browser the app was killed during must not leave session data behind (#113).
        runCatching { container.privateBrowserSession.clearIfLeftOpen() }
        setContent {
            val authViewModel: AuthViewModel = viewModel {
                AuthViewModel(container.authManager, container.adminMfaRepository)
            }
            val dictation: DictationViewModel = viewModel { DictationViewModel(container.speechDictation) }
            CompositionLocalProvider(LocalDictation provides dictation,
                ca.weeklydeals.app.ui.voice.LocalVoiceMessaging provides remember(container) { container.voiceMessagingService },
                ca.weeklydeals.app.ui.entries.LocalHandoff provides container.offlineHandoff,
                ca.weeklydeals.app.ui.entries.LocalSharedEntries provides container.sharedEntryStore) {
            WeeklyDealsTheme {
                // Keyboard edits count as activity for the auto lock (#14).
                ReportTyping(onTyping = autoLock::touch) {
                    WeeklyDealsApp(
                        authViewModel = authViewModel,
                        onPrivacyChanged = { privateScreen ->
                            if (privateScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        },
                        onDarkScreenChanged = { dark ->
                            // Match system-bar icons to the current cover or private screen palette.
                            WindowCompat.getInsetsController(window, window.decorView).apply {
                                isAppearanceLightStatusBars = !dark
                                isAppearanceLightNavigationBars = !dark
                            }
                        },
                        registerBackgroundExit = { backgroundExit = it },
                        registerAutoLock = { exit -> if (exit != null) autoLock.start(exit) else autoLock.stop() },
                        passcodeGate = container.passcodeGate,
                        onSetUpPin = container::setUpPin,
                        changePin = container::changePin,
                        verifyPassword = container.authManager::verifyPassword,
                        resetPin = container::resetForgottenPin,
                        alertCodeSettings = container.alertCodeSettings,
                        duressSettings = container.duressSettings,
                        coDesignStore = container.coDesignStore,
                        onUnlockDecoy = { container.unlockDecoy() },
                        onSecretAlert = container::triggerSecretAlert,
                        onUnlock = container::unlock,
                        onLock = container::lock,
                        supportCardContent = { card, modifier ->
                            ca.weeklydeals.app.ui.supportcards.SupportCardRoute(card, container.chapterRepository, modifier)
                        },
                        alertReceiptsContent = { modifier ->
                            ca.weeklydeals.app.ui.alerts.AlertReceiptsScreen(container.medicalAlertFirestore, container.medicalAlertViewerUid, container.contactRepository, modifier)
                        },
                        checkInContent = { openLocation, modifier ->
                            ca.weeklydeals.app.ui.checkin.CheckInRoute(container.checkIns, openLocation, modifier, showTitle = false)
                        },
                        nextChapterContent = { initialModule, onConsumed, onBack, evidenceContent, modifier ->
                            ca.weeklydeals.app.ui.chapter.NextChapterRoute(
                                repository = container.chapterRepository,
                                onBackToDashboard = onBack,
                                initialModule = initialModule,
                                onConsumedInitialModule = onConsumed,
                                evidenceExportContent = evidenceContent,
                                modifier = modifier,
                            )
                        },
                        preparationContent = { medical, links, modifier ->
                            if (medical) ca.weeklydeals.app.ui.preparation.PreparationRoute(container.preparationRepository, modifier)
                            else ca.weeklydeals.app.ui.preparation.SafetyPlanRoute(
                                container.preparationRepository, container.contactRepository, links, modifier,
                            )
                        },
                        medicalAlertsContent = { admin, onBack ->
                            ca.weeklydeals.app.ui.preparation.MedicalAlertsScreen(container.medicalAlertFirestore,
                                container.medicalAlertViewerUid, admin, onBack)
                        },
                        getMessageRepository = { container.messageRepository },
                        getContactRepository = { container.contactRepository },
                        getSosQueue = { container.sosQueue },
                        getLocationRepository = { container.locationRepository },
                        getDealRepository = { container.dealRepository },
                        getCoverVariantStore = { container.coverVariantStore },
                        getWeatherRepository = { container.weatherRepository },
                        getCartRepository = { container.cartRepository },
                        getCheckoutSession = { container.checkoutSession },
                        getAssistantGateway = { container.assistantGateway },
                        getSupportChatClient = { container.supportChatClient },
                        getNoteRepository = { container.noteRepository },
                        isDecoySpace = { container.inDecoySpace },
                        getDemoSeeder = {
                            if (BuildConfig.DEBUG) ca.weeklydeals.app.core.DemoSeeder(
                                notes = { container.noteRepository },
                                contacts = { container.contactRepository },
                                preparation = { container.preparationRepository },
                                setCover = { container.coverVariantStore.set(it) },
                            ) else null
                        },
                        getUnlockHistoryRepository = { container.unlockHistoryRepository },
                        getPrivateSettingsStore = { container.privateSettingsStore },
                        getWwfIntake = { container.intakeRepository.takeUnless { it is ca.weeklydeals.app.data.checkin.FakeIntakeRepository } },
                        startWwfSos = { container.onEmergencySoundDetected() },
                        shakeVoiceNote = container.shakeVoiceNote,
                        verifyPrivacyPin = container::verifyPrivacyPin,
                        eraseLocalData = container::eraseLocalData,
                        eraseCloudData = container::eraseCloudData,
                        soundAlertState = container.soundAlertState,
                        onCancelSoundAlert = { container.cancelSoundAlert() },
                        soundListening = container.soundListening,
                        onSoundListeningChange = { on ->
                            if (on) SoundAlertService.start(this) else SoundAlertService.stop(this)
                        },
                        phraseListening = container.phraseListening,
                        onPhraseListeningChange = { on ->
                            if (on) SoundAlertService.start(this, ListeningFeature.Phrase)
                            else SoundAlertService.stop(this, ListeningFeature.Phrase)
                        },
                        getResourceRepository = { container.resourceRepository },
                        getProfileRepository = { container.profileRepository },
                        getOnboardingRepository = { container.onboardingRepository },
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
                        getWalletGateway = { container.walletGateway },
                        getFakeCallScheduler = { (application as WeeklyDealsApplication).fakeCallScheduler },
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
                                getAlertCanceller = { container.alertCanceller },
                                getViewerSource = { container.locationViewerSource },
                                getSharingControl = { container.locationSharingControl },
                            )
                        },
                        nearbyServicesContent = { modifier ->
                            ca.weeklydeals.app.ui.nearby.NearbyServicesRoute(
                                getLocationRepository = { container.locationRepository },
                                getNearbyServices = { container.nearbyServices },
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
                                medicalAlertsContent = { back ->
                                    ca.weeklydeals.app.ui.preparation.MedicalAlertsScreen(container.medicalAlertFirestore,
                                        container.medicalAlertViewerUid, true, back)
                                },
                                // #128: Saad's Firestore intake store (#127) is not in AppContainer yet, so the
                                // Check-ins tab shows the fictional fake and says so. Swap in the real one here.
                                intakeRepository = remember { ca.weeklydeals.app.data.checkin.FakeIntakeRepository() },
                                intakeIsSample = true,
                            )
                        },
                    )
                }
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
    onDarkScreenChanged: (Boolean) -> Unit = {},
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
    duressSettings: DuressSettings? = null,
    coDesignStore: ca.weeklydeals.app.data.codesign.CoDesignSessionStore? = null,
    /** Opens the decoy space (story 92); runs off the main thread, like [onUnlock]. */
    onUnlockDecoy: () -> Unit = {},
    /** The cover search saw the alert code (12.2): queue an SOS, show nothing. */
    onSecretAlert: () -> Unit = {},
    onUnlock: (ByteArray) -> Unit = {},
    onLock: () -> Unit = {},
    preparationContent: (@Composable (Boolean, ca.weeklydeals.app.ui.preparation.SafetyPlanLinks, Modifier) -> Unit)? = null,
    medicalAlertsContent: (@Composable (Boolean, () -> Unit) -> Unit)? = null,
    alertReceiptsContent: (@Composable (Modifier) -> Unit)? = null,
    /** Pets and substance-use support cards (#130/#131); null keeps their tiles as placeholders. */
    supportCardContent: (@Composable (ca.weeklydeals.app.ui.supportcards.SupportCard, Modifier) -> Unit)? = null,
    checkInContent: (@Composable (onOpenLocation: () -> Unit, Modifier) -> Unit)? = null,
    nextChapterContent: (@Composable (
        initialModule: ca.weeklydeals.app.data.chapter.ChapterModule?,
        onConsumedInitialModule: () -> Unit,
        onBack: () -> Unit,
        evidenceExportContent: (@Composable (Modifier) -> Unit)?,
        Modifier,
    ) -> Unit)? = null,
    getMessageRepository: () -> MessageRepository? = { null },
    getContactRepository: () -> ContactRepository? = { null },
    getDealRepository: () -> DealRepository? = { null },
    getCoverVariantStore: () -> ca.weeklydeals.app.data.weather.CoverVariantStore? = { null },
    getWeatherRepository: () -> ca.weeklydeals.app.data.weather.WeatherRepository? = { null },
    getCartRepository: () -> CartRepository? = { null },
    getCheckoutSession: () -> CheckoutSession? = { null },
    getAssistantGateway: () -> ca.weeklydeals.app.ui.help.AssistantGateway? = { null },
    getSupportChatClient: () -> ca.weeklydeals.app.data.supportchat.SupportChatClient? = { null },
    getNoteRepository: () -> NoteRepository? = { null },
    getDemoSeeder: () -> ca.weeklydeals.app.core.DemoSeeder? = { null },
    isDecoySpace: () -> Boolean = { false },
    getUnlockHistoryRepository: () -> UnlockHistoryRepository? = { null },
    getWwfIntake: () -> ca.weeklydeals.app.data.checkin.IntakeRepository? = { null },
    startWwfSos: () -> Boolean = { false },
    getPrivateSettingsStore: () -> PrivateSettingsStore? = { null },
    shakeVoiceNote: ca.weeklydeals.app.ui.voice.ShakeVoiceNoteSession? = null,
    verifyPrivacyPin: suspend (String) -> Boolean = { false },
    eraseLocalData: suspend () -> Boolean = { false },
    eraseCloudData: suspend () -> Boolean = { true },
    soundAlertState: StateFlow<SoundAlertState>? = null,
    onCancelSoundAlert: () -> Unit = {},
    /** Sound detection (11.2): whether it listens, and the private Settings switch that turns it on or off. */
    soundListening: StateFlow<ListeningStatus>? = null,
    onSoundListeningChange: (Boolean) -> Unit = {},
    /** Trigger phrase (39.3): whether it is listened for, and the switch on the Voice trigger phrase page. */
    phraseListening: StateFlow<ListeningStatus>? = null,
    onPhraseListeningChange: (Boolean) -> Unit = {},
    getResourceRepository: () -> ResourceRepository? = { null },
    getProfileRepository: () -> ProfileRepository? = { null },
    getOnboardingRepository: () -> ca.weeklydeals.app.data.onboarding.OnboardingRepository? = { null },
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
    /** The Firestore wallet ledger (46.2); null keeps the in-memory sandbox (previews, no Firebase). */
    getWalletGateway: () -> WalletGateway? = { null },
    /** Schedules the fake incoming call (63.1); needs no unlocked database. */
    getFakeCallScheduler: () -> FakeCallScheduler? = { null },
    /** The manual SOS path, reused by Walking alone (story 110). */
    getSosQueue: () -> ca.weeklydeals.app.data.location.SosQueue? = { null },
    getLocationRepository: () -> ca.weeklydeals.app.data.location.LocationRepository? = { null },
    onUnlockTrustedVault: () -> Unit = {},
    offerNotifications: () -> Boolean = { false },
    onNotificationOfferAnswered: (allow: Boolean) -> Unit = {},
    shareLocationContent: (@Composable (Modifier) -> Unit)? = null,
    /** Nearby hospitals and police (#48), from the dashboard and the Safety Plan. */
    nearbyServicesContent: (@Composable (Modifier) -> Unit)? = null,
    /** The admin dashboard (35.x); the third argument opens the support inbox (#34). */
    adminContent: (@Composable (authState: AuthState, onExit: () -> Unit, onOpenSupportInbox: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    // Read in composition: the Instacart error Toast is shown later from a coroutine.
    val instacartError = stringResource(R.string.instacart_error)
    val privateSettings = remember { getPrivateSettingsStore() }
    val privateSettingsState = privateSettings?.state?.collectAsStateWithLifecycle()?.value ?: PrivateSettingsState()
    val configuration = LocalConfiguration.current
    val privateContext = remember(context, configuration, privateSettingsState.language) {
        if (privateSettingsState.language == HiddenAppLanguage.DEVICE) context else context.createConfigurationContext(
            android.content.res.Configuration(configuration).apply {
                setLocale(java.util.Locale.forLanguageTag(privateSettingsState.language.languageTag))
            })
    }
    val alertState = soundAlertState?.collectAsStateWithLifecycle()?.value ?: SoundAlertState.Idle
    val listeningStatus = soundListening?.collectAsStateWithLifecycle()?.value ?: ListeningStatus.Off
    val phraseListeningStatus = phraseListening?.collectAsStateWithLifecycle()?.value ?: ListeningStatus.Off
    LaunchedEffect(privateSettings) {
        try { privateSettings?.load() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* The settings route presents a retry if its encrypted file cannot load. */ }
    }
    // Private navigation deliberately is not saved or restored after process recreation.
    var screen by remember { mutableStateOf(Screen.Cover) }
    var query by remember { mutableStateOf("") }
    // The disguise shown while locked. A new choice in Settings applies the next time the app locks.
    val coverVariantStore = remember { getCoverVariantStore() }
    val weatherRepository = remember { getWeatherRepository() }
    var coverVariant by remember { mutableStateOf(coverVariantStore?.get() ?: ca.weeklydeals.app.data.weather.CoverVariant.DEALS) }
    var coverChoice by remember { mutableStateOf(coverVariant) }
    var companionPin by remember { mutableStateOf("") }
    var eraseCleanupFailed by remember { mutableStateOf(false) }
    var cloudEraseFailed by remember { mutableStateOf(false) }
    var retryingErase by remember { mutableStateOf(false) }
    var submittedQuery by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(CoverTab.Home) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    var trustedContacts by remember { mutableStateOf(emptyList<TrustedContactUiModel>()) }
    var chatPairingsVersion by remember { mutableStateOf(0) }
    var archiveLabels by remember { mutableStateOf(emptyMap<String, String>()) }
    var chatOperationJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingDocumentUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pendingDocumentUri = uri }
    // "Take a photo": the camera app writes to a private cache file that is deleted after import (#117).
    val captureContext = androidx.compose.ui.platform.LocalContext.current
    var captureFile by remember { mutableStateOf<java.io.File?>(null) }
    // Opening the camera leaves the app, and leaving runs exitToCover(), which clears captureFile.
    // The file handed to the camera is kept here instead, so the photo still waits for the next
    // unlock rather than being dropped when the camera returns.
    var cameraTarget by remember { mutableStateOf<java.io.File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = cameraTarget
        cameraTarget = null
        if (taken && file != null) {
            captureFile = file
            pendingDocumentUri = ca.weeklydeals.app.data.documents.SecureCapture.uriFor(captureContext, file)
        } else {
            ca.weeklydeals.app.data.documents.SecureCapture.purge(captureContext.cacheDir)
            captureFile = null
        }
    }
    fun clearCapture() {
        ca.weeklydeals.app.data.documents.SecureCapture.purge(captureContext.cacheDir)
        captureFile = null
    }
    fun launchDocumentCamera() {
        val file = cameraTarget ?: return
        runCatching { cameraLauncher.launch(ca.weeklydeals.app.data.documents.SecureCapture.uriFor(captureContext, file)) }
            .onFailure {
                cameraTarget = null
                clearCapture()
            }
    }
    // A library in the build (zxing) declares CAMERA, so Android opens the camera app only once
    // that permission is granted (#117).
    var documentCameraDenied by remember { mutableStateOf(false) }
    val documentCameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchDocumentCamera()
        } else {
            cameraTarget = null
            clearCapture()
            documentCameraDenied = true
        }
    }
    // "Log it now" photos (#125). The camera leaves the app, which locks it, so the result waits
    // here (entry id + private cache file only) and is attached after the next unlock.
    var logPhotoTarget by remember { mutableStateOf<ca.weeklydeals.app.ui.logitnow.PendingEntryPhoto?>(null) }
    var pendingLogPhoto by remember { mutableStateOf<ca.weeklydeals.app.ui.logitnow.PendingEntryPhoto?>(null) }
    val logCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val target = logPhotoTarget
        logPhotoTarget = null
        if (taken && target != null) pendingLogPhoto = target else target?.file?.delete()
    }
    // A library in the build declares CAMERA, so Android only opens the camera app once it is granted.
    var logCameraDenied by remember { mutableStateOf(false) }
    fun launchLogCamera() {
        val target = logPhotoTarget ?: return
        runCatching { logCameraLauncher.launch(target.uri) }.onFailure {
            target.file?.delete()
            logPhotoTarget = null
        }
    }
    val logCameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchLogCamera()
        } else {
            logPhotoTarget?.file?.delete()
            logPhotoTarget = null
            logCameraDenied = true
        }
    }
    val logPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = logPhotoTarget
        logPhotoTarget = null
        if (uri != null && target != null) pendingLogPhoto = target.copy(uri = uri)
    }
    // Both pickers leave the app, so their results wait here for the next unlock (#52).
    var pendingPlanContact by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingPlanExport by remember { mutableStateOf<android.net.Uri?>(null) }
    val planContactPicker = rememberLauncherForActivityResult(ca.weeklydeals.app.ui.preparation.PickPhoneContact()) { uri ->
        pendingPlanContact = uri
    }
    val planExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        pendingPlanExport = uri
    }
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
    // The cover cart (backlog #54); without a repository (previews, some tests) it stays empty.
    val cartRepository = remember { getCartRepository() }
    val cartViewModel = cartRepository?.let { repository -> viewModel { CartViewModel(repository) } }
    val cartQuantities = cartViewModel?.quantities?.collectAsStateWithLifecycle()?.value ?: emptyMap()
    // The Amazon page open in the private checkout browser, if any (#55).
    var checkoutUrl by remember { mutableStateOf<String?>(null) }
    val checkoutSession = remember { getCheckoutSession() }
    // Optional Instacart handoff (#108); only offered when a key is configured at build time.
    val instacartLinks = remember { ca.weeklydeals.app.data.cart.InstacartLinks(BuildConfig.INSTACART_API_KEY) }
    // The PIN chosen on Create Account, applied only once the account exists.
    var pendingPin by remember { mutableStateOf<String?>(null) }
    var showNotificationOffer by remember { mutableStateOf(false) }
    var viewingMessages by remember { mutableStateOf(false) }
    // The trusted dashboard's chat with one supported person is open (#10).
    var trustedChatOpen by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Sign-in and the signed-in check below may both route; only one may open the store.
    val routingLock = remember { Mutex() }
    var searchGeneration by remember { mutableLongStateOf(0L) }
    var pendingPinSearch by remember { mutableStateOf<Long?>(null) }

    fun invalidateCoverSearch() {
        searchGeneration++
        pendingPinSearch = null
    }

    /** [quick] = the Quick Exit button: someone may be looking, so even companion mode shows the grocery cover. */
    fun exitToCover(quick: Boolean = false) {
        invalidateCoverSearch()
        companionPin = ""
        // Admin sessions never linger on a phone that looks like a deals app: Back, backgrounding,
        // Quick Exit and sign-out from the admin dashboard or the support inbox all end the
        // admin's sign-in, not only the database lock (backlog 35.5).
        if (screen == Screen.Admin || screen == Screen.SupportInbox) authViewModel.signOut()
        archiveLabels = emptyMap()
        pendingDocumentUri = null
        clearCapture()
        pendingPlanContact = null
        pendingPlanExport = null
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
        val storedCover = coverVariantStore?.get() ?: ca.weeklydeals.app.data.weather.CoverVariant.DEALS
        coverVariant = if (quick && storedCover == ca.weeklydeals.app.data.weather.CoverVariant.COMPANION) ca.weeklydeals.app.data.weather.CoverVariant.DEALS else storedCover
        coverChoice = storedCover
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
        // The PIN is cleared immediately. A repeated arrow/IME submission of that empty
        // field must not invalidate the valid unlock that is still opening the store.
        if (input.isEmpty() && pendingPinSearch != null) return
        val generation = ++searchGeneration
        val pinSearch = PasscodeGate.CODE.matches(input)
        pendingPinSearch = if (pinSearch) generation else null
        fun isCurrentSearch() = generation == searchGeneration && screen == Screen.Cover &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (pinSearch) query = ""
        scope.launch {
            val result = passcodeGate?.submit(input)
                ?: if (PasscodeGate.CODE.matches(input)) GateResult.Rejected else GateResult.Search(input)
            when (result) {
                is GateResult.Search -> if (isCurrentSearch()) submittedQuery = result.text
                // An unmatched code produces the same result as an ordinary empty search.
                GateResult.Rejected -> if (isCurrentSearch()) submittedQuery = "\u0000"
                // The alert code looks exactly like a wrong code; the SOS goes out in the background.
                GateResult.Alert -> {
                    if (isCurrentSearch()) submittedQuery = "\u0000"
                    onSecretAlert()
                }
                // The duress PIN (story 92) opens the decoy space exactly like a real unlock: same
                // lock, same animation, same screen. The silent alert, if on, never shows anything.
                is GateResult.Duress -> {
                    if (result.silentAlert) onSecretAlert()
                    try {
                        val opened = routingLock.withLock {
                            runPrivateUnlock(
                                isCurrent = ::isCurrentSearch,
                                unlock = { withContext(Dispatchers.IO) { onUnlockDecoy() } },
                                lock = onLock,
                            )
                        }
                        if (opened) {
                            submittedQuery = ""
                            screen = Screen.Dashboard
                        } else if (isCurrentSearch()) {
                            submittedQuery = "\u0000"
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (isCurrentSearch()) submittedQuery = "\u0000"
                    }
                }
                is GateResult.Unlocked -> {
                    // Opening the database performs the SQLCipher key derivation, which blocks.
                    // A failure here (wrong key, unreadable file) must look like any other bad
                    // code, never a crash: a crash on the cover would give the disguise away.
                    var opened = false
                    try {
                        opened = routingLock.withLock {
                            runPrivateUnlock(
                                isCurrent = ::isCurrentSearch,
                                unlock = { withContext(Dispatchers.IO) { onUnlock(result.key) } },
                                lock = onLock,
                            )
                        }
                        if (opened) {
                            submittedQuery = ""
                            screen = Screen.Dashboard
                        } else if (isCurrentSearch()) {
                            submittedQuery = "\u0000"
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (isCurrentSearch()) submittedQuery = "\u0000"
                    } finally {
                        // A successful unlock transfers key ownership to the container.
                        if (!opened) result.key.fill(0)
                    }
                }
            }
        }.invokeOnCompletion {
            // A stale completion must not clear a newer request's duplicate-submit guard.
            if (pendingPinSearch == generation) pendingPinSearch = null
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
                privateContext.getString(R.string.hidden_root_person_1_s_6c28fa, pairing.partnerUid.takeLast(4))
            } else {
                localContact?.name?.takeIf(String::isNotBlank)
                    ?: privateContext.getString(R.string.hidden_root_contact_1_s_9898ae, pairing.partnerUid.takeLast(4))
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
                    chatState = chatState.copy(canSend = false, errorMessage = UiText.Resource(R.string.hidden_root_connections_timed_out_check_your_connection_and__8c4655))
                } catch (_: Exception) {
                    chatState = chatState.copy(canSend = false, errorMessage = UiText.Resource(R.string.hidden_root_could_not_verify_paired_contacts_check_your_acco_17b919))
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

    fun voiceChatContext(): ca.weeklydeals.app.data.voice.VoiceChatContext? {
        if (!chatState.canSend || chatState.isRefreshingPairings || chatState.isSending) return null
        return ca.weeklydeals.app.data.voice.VoiceChatContext(
            chatConversationId ?: return null, chatRemoteConversationId ?: return null,
            getMessageRepository() ?: return null, getFirebaseMessageDataSource() ?: return null,
            getOutboxQueue() ?: return null, chatState.selectedExpiry.expiresAt(System.currentTimeMillis()),
        )
    }

    fun sendChatMessage(body: String) {
        val repository = getMessageRepository()
        val conversationId = chatConversationId
        // Capture the selected recipient before suspension; changing tabs must not reroute a message.
        val remoteId = chatRemoteConversationId
        val syncSource = getFirebaseMessageDataSource()
        val outbox = getOutboxQueue()
        val expiresAt = chatState.selectedExpiry.expiresAt(System.currentTimeMillis())
        if (repository == null || conversationId == null || remoteId == null || syncSource == null || outbox == null ||
            !chatState.canSend || chatState.isRefreshingPairings || chatState.isSending) {
            chatState = chatState.copy(
                errorMessage = UiText.Resource(R.string.hidden_root_select_a_verified_paired_contact_before_sending__fe26e1),
            )
            return
        }
        chatState = chatState.copy(isSending = true, errorMessage = null)
        chatOperationJob = scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    repository.send(conversationId, body, expiresAt = expiresAt)
                }
                if (saved != null) {
                    // The outbox sends it now, or once the phone reconnects, even after Exit
                    // (backlog 22.3). It stays "awaiting server" until the chat listener sees it.
                    val queued = try {
                        withContext(Dispatchers.IO) {
                            outbox.queueMessage(saved.id, remoteId, syncSource.encrypt(remoteId, saved), saved.expiresAt)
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
                            errorMessage = UiText.Resource(R.string.hidden_root_saved_on_this_device_but_it_could_not_be_sent_f523d1),
                        )
                        return@launch
                    }
                }
                chatState = chatState.copy(
                    isSending = false,
                    errorMessage = if (saved == null) {
                        UiText.Resource(R.string.hidden_root_this_conversation_is_read_only_fae39f)
                    } else {
                        null
                    },
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                chatState = chatState.copy(
                    isSending = false,
                    errorMessage = UiText.Resource(R.string.hidden_root_message_could_not_be_saved_please_try_again_281940),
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
            chatState = ChatUiState(errorMessage = UiText.Resource(R.string.hidden_root_private_message_storage_is_unavailable_d91d72))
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
                chatState = ChatUiState(errorMessage = UiText.Resource(R.string.hidden_root_private_message_storage_is_unavailable_d91d72))
                return@LaunchedEffect
            }
            chatThreads = emptyList()
            selectedChatThreadId = local.id
            chatConversationId = local.id
            chatRemoteConversationId = null
            chatState = ChatUiState(
                connectionMessage = UiText.Resource(R.string.hidden_root_couldn_t_load_paired_chats_local_messages_are_st_d4874a),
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
                    chatState = chatState.copy(canSend = false, errorMessage = UiText.Resource(R.string.hidden_root_messaging_connection_could_not_be_verified_refre_b3f427))
                },
            )
        } else {
            null
        }
        chatState = ChatUiState(
            isLoading = true,
            selectedExpiry = chatState.selectedExpiry,
            threads = chatThreads,
            selectedThreadId = selectedChatThreadId,
            canSend = listener != null,
            unpairedContacts = chatState.unpairedContacts,
            errorMessage = chatState.errorMessage,
            connectionMessage = if (listener == null) {
                UiText.Resource(R.string.hidden_root_no_active_messaging_connection_refresh_connectio_a25512)
            } else {
                UiText.Resource(R.string.hidden_root_encrypted_messaging_is_available_sent_to_server__4758a4)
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
                            expiresAt = message.expiresAt,
                        )
                    },
                    isLoading = false,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            chatState = chatState.copy(isLoading = false, errorMessage = UiText.Resource(R.string.hidden_root_messages_could_not_be_loaded_please_try_again_d95581))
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
            trustedContactsUiState = trustedContactsUiState.copy(isLoading = false, errorMessage = UiText.Resource(R.string.hidden_root_contacts_could_not_be_loaded_try_again_6426c0))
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

    DisposableEffect(screen, coverVariant) {
        onPrivacyChanged(ca.weeklydeals.app.ui.cover.WindowSecurity.shouldSecure(screen == Screen.Cover, coverVariant))
        onDispose { }
    }
    val hiddenScreen = screen in setOf(Screen.Dashboard, Screen.TrustedDashboard, Screen.SupportInbox, Screen.Admin)
    val darkScreen = (screen == Screen.Cover && coverVariant == ca.weeklydeals.app.data.weather.CoverVariant.DEALS && checkoutUrl == null) || (hiddenScreen && privateSettingsState.theme.isDark(isSystemInDarkTheme()))
    DisposableEffect(darkScreen) {
        onDarkScreenChanged(darkScreen)
        onDispose { }
    }
    DisposableEffect(Unit) {
        registerBackgroundExit {
            if (screen != Screen.Cover) exitToCover() else invalidateCoverSearch()
        }
        onDispose { registerBackgroundExit(null) }
    }
    // The microphone never keeps listening behind the cover (design doc 3.2.11). The lifecycle
    // callback matters: once the app is in the background Compose is paused, so the screen
    // effect alone would not run until the user came back.
    val dictation = LocalDictation.current
    DisposableEffect(dictation, screen) {
        onDispose { dictation?.cancel() }
    }
    DisposableEffect(dictation, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) dictation?.cancel()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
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

    if (screen == Screen.Cover && eraseCleanupFailed) {
        AlertDialog(
            onDismissRequest = { if (!retryingErase) eraseCleanupFailed = false },
            title = { Text(stringResource(R.string.private_cleanup_title)) },
            text = { Text(stringResource(R.string.private_cleanup_failed)) },
            confirmButton = { TextButton(enabled = !retryingErase, onClick = {
                retryingErase = true
                scope.launch {
                    try { eraseCleanupFailed = !eraseLocalData() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { eraseCleanupFailed = true }
                    finally { retryingErase = false }
                }
            }) { Text(stringResource(R.string.private_cleanup_retry)) } },
        )
    }
    // After the phone dialog, so a retryable phone cleanup is offered first. Signed out by now, so
    // the cloud erase cannot be retried here: the text says to sign in again and repeat it (13.3).
    if (screen == Screen.Cover && cloudEraseFailed && !eraseCleanupFailed) {
        AlertDialog(
            onDismissRequest = { cloudEraseFailed = false },
            title = { Text(stringResource(R.string.private_cleanup_title)) },
            text = { Text(stringResource(R.string.private_cloud_cleanup_failed)) },
            confirmButton = { TextButton(onClick = { cloudEraseFailed = false }) { Text(stringResource(android.R.string.ok)) } },
        )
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

    HiddenAppLocale(if (hiddenScreen) privateSettingsState.language else HiddenAppLanguage.DEVICE) {
    WeeklyDealsTheme(darkTheme = darkScreen, privateScreen = hiddenScreen) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            when (screen) {
                Screen.Cover -> if (coverVariant == ca.weeklydeals.app.data.weather.CoverVariant.COMPANION) {
                    ca.weeklydeals.app.ui.cover.CompanionCoverScreen(
                        pin = companionPin,
                        showError = submittedQuery.isNotEmpty(),
                        onPinChange = { companionPin = it; if (submittedQuery.isNotEmpty()) submittedQuery = "" },
                        onSubmit = {
                            query = ca.weeklydeals.app.ui.cover.CompanionPin.toGateInput(companionPin)
                            companionPin = ""
                            onSearch()
                        },
                        onRestoreDisguise = {
                            coverVariantStore?.set(ca.weeklydeals.app.data.weather.CoverVariant.DEALS)
                            coverVariant = ca.weeklydeals.app.data.weather.CoverVariant.DEALS
                            coverChoice = ca.weeklydeals.app.data.weather.CoverVariant.DEALS
                            companionPin = ""
                            submittedQuery = ""
                        },
                        onCallEmergency = {
                            runCatching {
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:911")))
                            }
                        },
                    )
                } else if (coverVariant == ca.weeklydeals.app.data.weather.CoverVariant.WEATHER) {
                    // Same search state and the same onSearch as the Deals cover, so a typed code goes
                    // through the same gate and a rejected one reads as "City not found".
                    ca.weeklydeals.app.ui.cover.weather.WeatherCoverScreen(
                        query = query,
                        submittedQuery = submittedQuery,
                        onQueryChange = {
                            if (it != query && pendingPinSearch != null) invalidateCoverSearch()
                            query = it
                        },
                        onSearch = ::onSearch,
                        onClearSearch = {
                            invalidateCoverSearch()
                            query = ""
                            submittedQuery = ""
                        },
                        repository = weatherRepository,
                        signedIn = signedIn,
                        onOpenAccount = { invalidateCoverSearch(); screen = Screen.CreateAccount },
                        onSignOut = authViewModel::signOut,
                        onResetPin = if (resetPin != null) ({ screen = Screen.ResetPin }) else null,
                    )
                } else if (checkoutUrl != null) {
                    CheckoutScreen(url = checkoutUrl!!, session = checkoutSession, onClose = { checkoutUrl = null })
                } else CoverScreen(
                    onClearSearch = {
                        invalidateCoverSearch()
                        query = ""
                        submittedQuery = ""
                    },
                    query = query,
                    submittedQuery = submittedQuery,
                    onQueryChange = {
                        if (it != query && pendingPinSearch != null) invalidateCoverSearch()
                        query = it
                    },
                    onSearch = ::onSearch,
                    tab = tab,
                    onTabChange = { invalidateCoverSearch(); tab = it; query = ""; submittedQuery = "" },
                    savedIds = saved,
                    onToggleSaved = { id -> saved = if (id in saved) saved - id else saved + id },
                    onOpenAccount = { invalidateCoverSearch(); screen = Screen.CreateAccount },
                    signedIn = signedIn,
                    onSignOut = authViewModel::signOut,
                    onResetPin = if (resetPin != null) ({ screen = Screen.ResetPin }) else null,
                    uiState = dealsUiState,
                    onRetry = ::refreshDeals,
                    products = dealProducts,
                    cartQuantities = cartQuantities,
                    onAddToCart = { asin -> cartViewModel?.add(asin) },
                    onDecreaseInCart = { asin -> cartViewModel?.decrease(asin) },
                    onRemoveFromCart = { asin -> cartViewModel?.remove(asin) },
                    onCheckout = { lines -> checkoutUrl = AmazonLinks.cart(lines) },
                    onViewProduct = { asin -> checkoutUrl = AmazonLinks.product(asin) },
                    onShopLocal = if (instacartLinks.isConfigured) { items ->
                        scope.launch {
                            val link = instacartLinks.shoppingListUrl(items)
                            if (screen == Screen.Cover) {
                                if (link != null) checkoutUrl = link
                                else android.widget.Toast.makeText(context, instacartError, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                        Unit
                    } else null,
                    assistant = { close -> ca.weeklydeals.app.ui.help.AssistantScreen(ca.weeklydeals.app.ui.help.AssistantMode.Shopping, getAssistantGateway(), signedIn, onClose = close) },
                )
                Screen.ResetPin -> Column(Modifier.fillMaxSize()) {
                    TextButton(
                        onClick = {
                            screen = Screen.Cover
                            tab = CoverTab.Settings
                        },
                        modifier = Modifier.testTag("resetPinBack"),
                    ) {
                        Text(stringResource(R.string.hidden_root_settings_861b68))
                    }
                    Text(
                        stringResource(R.string.hidden_root_reset_privacy_pin_96b0ff),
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
                    onCoverChoice = if (coverVariantStore != null) ({ coverVariantStore.set(it) }) else null,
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
                    val entrySharing = ca.weeklydeals.app.ui.entries.LocalSharedEntries.current
                    val journal = if (repository != null) {
                        viewModel<SecurityEventsViewModel>(viewModelStoreOwner = journalOwner) {
                            SecurityEventsViewModel(repository) { id ->
                                checkNotNull(entrySharing).confirmDeletion(id)
                            }
                        }
                    } else null
                    // Cleared with the dashboard, so an unsaved "Log it now" draft never outlives the session (#125).
                    val logItNow = if (repository != null) {
                        viewModel<ca.weeklydeals.app.ui.logitnow.LogItNowViewModel>(viewModelStoreOwner = journalOwner) {
                            ca.weeklydeals.app.ui.logitnow.LogItNowViewModel(
                                ca.weeklydeals.app.ui.logitnow.LogItNowViewModel.saverFor(repository),
                                getDocumentRepository()?.let(ca.weeklydeals.app.ui.logitnow.LogItNowViewModel::voiceSaverFor),
                                ca.weeklydeals.app.ui.logitnow.LogItNowViewModel.photoAttacherFor(repository),
                            )
                        }
                    } else null
                    LaunchedEffect(logCameraDenied, logItNow) {
                        if (logCameraDenied && logItNow != null) {
                            logItNow.reportPhotoProblem(R.string.log_now_camera_denied)
                            logCameraDenied = false
                        }
                    }
                    // A photo taken or picked for a saved entry is added once the space is unlocked.
                    LaunchedEffect(pendingLogPhoto, logItNow) {
                        val pending = pendingLogPhoto ?: return@LaunchedEffect
                        if (logItNow == null) return@LaunchedEffect
                        logItNow.attachPhoto(
                            pending.noteId,
                            load = { NotePhotoImporter.read(context.contentResolver, java.util.UUID.randomUUID().toString(), pending.uri) },
                            onDone = {
                                pending.file?.delete()
                                pendingLogPhoto = null
                            },
                        )
                    }
                    val journalState = journal?.state?.collectAsStateWithLifecycle()?.value
                        ?: NotesIncidentsUiState(errorMessage = UiText.Resource(R.string.hidden_root_unlock_your_private_store_to_load_entries_51f2ef))
                    val resourceRepository = remember { getResourceRepository() }
                    val resources = if (resourceRepository != null) {
                        viewModel<ResourcesViewModel>(viewModelStoreOwner = journalOwner) {
                            ResourcesViewModel(resourceRepository)
                        }
                    } else null
                    val resourcesState = resources?.state?.collectAsStateWithLifecycle()?.value
                        ?: ResourcesUiState(isLoading = false, loadError = UiText.Resource(R.string.hidden_root_unlock_your_private_store_to_load_services_077362))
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
                        ?: ProfileUiState(loading = false, error = UiText.Resource(R.string.hidden_root_unlock_your_private_store_to_load_your_profile_2eaa3b))
                    val context = LocalContext.current.applicationContext
                    val documentRepository = remember { getDocumentRepository() }
                    val documentModel = if (documentRepository != null) {
                        viewModel<DocumentsViewModel>(viewModelStoreOwner = journalOwner) {
                            DocumentsViewModel(context, documentRepository, getDocumentSharing(), getCurrentRole)
                        }
                    } else null
                    val documentsState = documentModel?.state?.collectAsStateWithLifecycle()?.value ?: DocumentsUiState()
                    LaunchedEffect(documentCameraDenied, documentModel) {
                        if (documentCameraDenied && documentModel != null) {
                            documentModel.showError(UiText.Resource(R.string.docs_camera_denied))
                            documentCameraDenied = false
                        }
                    }
                    val archiveRepository = remember { getMessageRepository() }
                    val archiveModel = if (archiveRepository != null) {
                        viewModel<ArchiveViewModel>(viewModelStoreOwner = journalOwner) { ArchiveViewModel(archiveRepository) }
                    } else null
                    val archiveState = archiveModel?.state?.collectAsStateWithLifecycle()?.value ?: ArchiveUiState()
                    // The ledger needs a signed-in survivor; otherwise test funds stay in this session only.
                    val walletGateway = remember(signedIn) { if (signedIn) getWalletGateway() else null }
                    val wallet = viewModel<WalletViewModel>(
                        viewModelStoreOwner = journalOwner,
                        key = if (walletGateway != null) "wallet-ledger" else "wallet-sandbox",
                    ) {
                        WalletViewModel(walletGateway ?: InMemorySandboxWalletGateway())
                    }
                    val walletState by wallet.state.collectAsStateWithLifecycle()
                    val fakeCallScheduler = remember { getFakeCallScheduler() }
                    val fakeCallContext = LocalContext.current.applicationContext
                    val fakeCall = if (fakeCallScheduler != null) {
                        viewModel<FakeCallViewModel>(viewModelStoreOwner = journalOwner) {
                            FakeCallViewModel(
                                scheduler = fakeCallScheduler,
                                canUseFullScreenIntent = fakeCallContext::canUseFullScreenCalls,
                                notificationsEnabled = {
                                    fakeCallContext.getSystemService(android.app.NotificationManager::class.java)
                                        ?.areNotificationsEnabled() != false
                                },
                            )
                        }
                    } else null
                    // Guided setup (#56) shows first until it is finished or saved for later.
                    val onboardingRepository = remember { getOnboardingRepository() }
                    ca.weeklydeals.app.ui.onboarding.OnboardingHost(if (getWwfIntake() == null) onboardingRepository else null, onQuickExit = { exitToCover(quick = true) }) { setupCard ->
                    DashboardScreen(
                        decoyMode = isDecoySpace(),
                    homeCard = setupCard,
                    wwfIntake = if (isDecoySpace()) null else getWwfIntake(),
                    wwfUid = (authState as? AuthState.SignedIn)?.uid.orEmpty(),
                    startWwfSos = startWwfSos,
                    startInDocuments = pendingDocumentUri != null,
                    startInSafetyPlan = pendingPlanContact != null || pendingPlanExport != null,
                    safetyPlanLinks = ca.weeklydeals.app.ui.preparation.SafetyPlanLinks(
                        pendingContact = pendingPlanContact,
                        pendingExport = pendingPlanExport,
                        pickPhoneContact = {
                            try { planContactPicker.launch(Unit) } catch (_: android.content.ActivityNotFoundException) { }
                        },
                        // A neutral name: the file shows in the phone's recent files.
                        chooseExportFile = {
                            try { planExportPicker.launch("notes.pdf") } catch (_: android.content.ActivityNotFoundException) { }
                        },
                        contactHandled = { pendingPlanContact = null },
                        exportHandled = { pendingPlanExport = null },
                    ),
                    preparationContent = preparationContent,
                    alertReceiptsContent = alertReceiptsContent,
                    supportCardContent = supportCardContent,
                    checkInContent = checkInContent,
                    nextChapterContent = if (nextChapterContent != null) ({ initialModule, onConsumed, onBack, modifier ->
                        nextChapterContent(
                            initialModule,
                            onConsumed,
                            onBack,
                            { exportModifier ->
                                val notes = getNoteRepository()
                                if (notes != null) ca.weeklydeals.app.ui.export.EvidenceExportRoute(notes, verifyPrivacyPin, exportModifier)
                                else Text(stringResource(R.string.evidence_unavailable))
                            },
                            modifier,
                        )
                    }) else null,
                    documentsState = documentsState,
                    pendingDocumentUri = pendingDocumentUri,
                    onPickDocument = { photo -> documentPicker.launch(if (photo) arrayOf("image/*") else arrayOf("*/*")) },
                    onTakeDocumentPhoto = {
                        clearCapture()
                        cameraTarget = ca.weeklydeals.app.data.documents.SecureCapture.newCaptureFile(captureContext.cacheDir)
                        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                            captureContext, android.Manifest.permission.CAMERA,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (granted) launchDocumentCamera() else documentCameraPermission.launch(android.Manifest.permission.CAMERA)
                    },
                    onImportDocument = { uri, category, sensitive -> documentModel?.import(uri, category, sensitive) { pendingDocumentUri = null; clearCapture() } },
                    onCreateDocumentInvite = { documentModel?.createInvite() },
                    onAcceptDocumentInvite = { documentModel?.acceptInvite(it) },
                    onRefreshDocuments = { documentModel?.refresh() },
                    onShareDocument = { id, case, trusted -> documentModel?.share(id, case, trusted) },
                    onRevokeDocument = { documentModel?.revoke(it) },
                    onDeleteDocument = { documentModel?.delete(it) },
                    journalTools = repository,
                    shortcutSettings = privateSettings,
                    onSaveRedacted = { bitmap -> documentModel?.saveRedacted(bitmap) },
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
                                catch (_: Exception) { chatState = chatState.copy(errorMessage = UiText.Resource(R.string.hidden_root_conversation_could_not_be_archived_try_again_02e4e3)) }
                            }
                        }
                    },
                    profileState = profileState,
                    onSaveProfile = { profile?.save(it) },
                    onReloadProfile = { profile?.reload() },
                    onRetryProfileSharing = { profile?.retryPublish() },
                    resourcesState = resourcesState,
                    onRefreshResources = { resources?.refresh() },
                    onSaveResourceCard = { id, reminder -> requireNotNull(resourceRepository).saveOfflineCard(id, reminder) },
                    onRetryResources = { resources?.retry() },
                    onQuickExit = { exitToCover(quick = true) },
                    onRefreshMessagePairings = ::refreshMessagePairings,
                    chatState = chatState,
                    voiceChatContext = voiceChatContext(),
                    onSelectChatThread = ::selectChatThread,
                    onSendChatMessage = ::sendChatMessage,
                    onSelectChatExpiry = { chatState = chatState.copy(selectedExpiry = it) },
                    helpContent = { modifier -> ca.weeklydeals.app.ui.help.AssistantScreen(ca.weeklydeals.app.ui.help.AssistantMode.Guide, getAssistantGateway(), modifier = modifier, talkClient = getSupportChatClient()) },
                    helpWithChapterContent = { onOpenChapter, modifier ->
                        ca.weeklydeals.app.ui.help.AssistantScreen(
                            ca.weeklydeals.app.ui.help.AssistantMode.Guide,
                            getAssistantGateway(),
                            modifier = modifier,
                            onOpenChapterModule = onOpenChapter,
                            talkClient = getSupportChatClient(),
                        )
                    },
                    fakeCallContent = if (fakeCall != null) ({ back, modifier -> FakeCallRoute(fakeCall, back, modifier) }) else null,
                    walkingAloneContent = { modifier ->
                        ca.weeklydeals.app.ui.safewalk.WalkingAloneRoute(
                            getLocationRepository = getLocationRepository,
                            getSosQueue = getSosQueue,
                            verifyPin = verifyPrivacyPin,
                            modifier = modifier,
                        )
                    },
                    callMeOutContent = { openFakeCall, modifier ->
                        ca.weeklydeals.app.ui.callout.CallMeOutRoute(
                            getContactRepository = getContactRepository,
                            onStartFakeCall = if (fakeCall != null) openFakeCall else null,
                            modifier = modifier,
                        )
                    },
                    codeWordContent = { modifier ->
                        ca.weeklydeals.app.ui.codeword.CodeWordRoute(
                            getContactRepository = getContactRepository,
                            modifier = modifier,
                        )
                    },
                    startInLogItNow = pendingLogPhoto != null,
                    logItNowContent = logItNow?.let { vm ->
                        { exit, modifier ->
                            ca.weeklydeals.app.ui.logitnow.LogItNowRoute(
                                vm, exit, modifier,
                                onTakePhoto = { noteId ->
                                    logPhotoTarget?.file?.delete()
                                    val file = ca.weeklydeals.app.data.documents.SecureCapture.newCaptureFile(captureContext.cacheDir)
                                    val uri = ca.weeklydeals.app.data.documents.SecureCapture.uriFor(captureContext, file)
                                    logPhotoTarget = ca.weeklydeals.app.ui.logitnow.PendingEntryPhoto(noteId, uri, file)
                                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                        captureContext, android.Manifest.permission.CAMERA,
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (granted) launchLogCamera() else logCameraPermission.launch(android.Manifest.permission.CAMERA)
                                },
                                onPickPhoto = { noteId ->
                                    logPhotoTarget = ca.weeklydeals.app.ui.logitnow.PendingEntryPhoto(noteId, android.net.Uri.EMPTY, null)
                                    runCatching {
                                        logPhotoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }.onFailure { logPhotoTarget = null }
                                },
                            )
                        }
                    },
                    walletContent = { back, modifier -> WalletScreen(walletState, wallet::setAmount, wallet::addTestFunds, wallet::refresh, back, modifier) },
                    settingsContent = if (privateSettings != null) ({ change, alert, duress, coDesign, modifier ->
                        CompositionLocalProvider(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides journalOwner) {
                        PrivateSettingsNavigation(
                            settings = privateSettings,
                            history = getUnlockHistoryRepository(),
                            notes = getNoteRepository(),
                            verifyPin = verifyPrivacyPin,
                            eraseData = {
                                runLocalErase({
                                    eraseCloudThenLocal(eraseCloudData, eraseLocalData) { cloudEraseFailed = !it }
                                }) { success ->
                                    eraseCleanupFailed = !success
                                    exitToCover()
                                    authViewModel.signOut()
                                }
                            },
                            onErased = {}, // Completion is owned above even if this page is disposed.
                            onChangePin = change,
                            onAlertCode = alert,
                            onDuress = duress,
                            onCoDesign = coDesign,
                            coverVariant = coverChoice,
                            onCoverVariantChange = { choice ->
                                coverVariantStore?.set(choice)
                                coverChoice = choice
                            },
                            demo = remember { getDemoSeeder() },
                            onDemoApplied = { coverChoice = coverVariantStore?.get() ?: ca.weeklydeals.app.data.weather.CoverVariant.DEALS },
                            modifier = modifier,
                            soundListening = listeningStatus,
                            onSoundListeningChange = onSoundListeningChange,
                            phraseListening = phraseListeningStatus,
                            onPhraseListeningChange = onPhraseListeningChange,
                        )
                        }
                    }) else null,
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
                                    errorMessage = UiText.Resource(R.string.hidden_root_could_not_refresh_trusted_contacts_check_firebas_b21cb5),
                                )
                            }
                        }
                    },
                    onSaveTrustedContact = { id, draft ->
                        val contacts = getContactRepository()
                        if (contacts == null) {
                            trustedContactsUiState = trustedContactsUiState.copy(
                                errorMessage = UiText.Resource(R.string.hidden_root_private_contact_storage_is_unavailable_796aa3),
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
                                    errorMessage = UiText.Resource(R.string.hidden_root_contact_could_not_be_saved_check_the_name_relati_5f2cac),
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
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = UiText.Resource(R.string.hidden_root_contact_could_not_be_removed_try_again_cf3868))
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
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = UiText.Resource(R.string.hidden_root_sos_selection_could_not_be_saved_try_again_8b3bcb))
                            }
                        }
                    },
                    onMoveContact = { id, up ->
                        // Backlog #45: reorder trusted contacts by priority.
                        val contacts = getContactRepository()
                        if (contacts != null) scope.launch {
                            try {
                                val current = contacts.observeAll().first().map { it.id }
                                val index = current.indexOf(id)
                                if (index < 0) return@launch
                                val swapWith = if (up) index - 1 else index + 1
                                if (swapWith !in current.indices) return@launch
                                val reordered = current.toMutableList()
                                val tmp = reordered[index]; reordered[index] = reordered[swapWith]; reordered[swapWith] = tmp
                                contacts.reorder(reordered)
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = null)
                            } catch (error: CancellationException) { throw error }
                            catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(errorMessage = UiText.Dynamic("Contact order could not be saved. Try again."))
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
                                    pairingMessage = UiText.Resource(R.string.hidden_root_invite_ready_share_the_code_with_1_s_982f51, listOf(trustedContacts.firstOrNull { it.id == id }?.name ?: privateContext.getString(R.string.hidden_root_your_contact_7b13a7))),
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingErrorMessage = UiText.Resource(R.string.hidden_root_could_not_create_an_invite_check_your_connection_08a084),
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
                                    pairingMessage = UiText.Resource(R.string.hidden_root_connections_refreshed_f92570),
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingErrorMessage = UiText.Resource(R.string.hidden_root_could_not_refresh_connections_check_your_connect_5b4469),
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
                                    pairingMessage = UiText.Resource(R.string.hidden_root_connected_open_messages_to_chat_securely_0bb5df),
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                trustedContactsUiState = trustedContactsUiState.copy(
                                    isPairingBusy = false,
                                    pairingErrorMessage = UiText.Resource(R.string.hidden_root_could_not_connect_check_the_code_and_your_connec_3df7ae),
                                )
                            }
                        }
                    },
                    shareLocationContent = shareLocationContent,
                    nearbyServicesContent = nearbyServicesContent,
                    changePinContent = changePin?.let { change ->
                        { modifier ->
                            ChangePinRoute(
                                changePin = change,
                                modifier = modifier,
                                isAlertCode = { pin -> alertCodeSettings?.isAlertCode(pin) == true },
                            )
                        }
                    },
                    duressContent = duressSettings?.let { settings ->
                        { modifier -> DuressRoute(settings = settings, modifier = modifier) }
                    },
                    coDesignContent = coDesignStore?.let { store ->
                        { canTry, onTryFeature, modifier ->
                            CompositionLocalProvider(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides journalOwner) {
                                ca.weeklydeals.app.ui.codesign.CoDesignRoute(
                                    store = store,
                                    canTry = canTry,
                                    onTryFeature = onTryFeature,
                                    modifier = modifier,
                                )
                            }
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
                                stringResource(R.string.hidden_root_support_isn_t_available_right_now_14a905),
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
                    var trustedDocumentsOpen by remember { mutableStateOf(false) }
                    val trustedDocumentContext = LocalContext.current.applicationContext
                    val trustedSharing = remember { getDocumentSharing() }
                    val trustedDocuments = if (trustedSharing != null) {
                        viewModel<DocumentsViewModel>(viewModelStoreOwner = trustedOwner) {
                            DocumentsViewModel(trustedDocumentContext, null, trustedSharing, getCurrentRole)
                        }
                    } else null
                    val trustedDocumentsState = trustedDocuments?.state?.collectAsStateWithLifecycle()?.value
                        ?: DocumentsUiState(role = Role.TRUSTED, error = UiText.Resource(R.string.hidden_root_document_sharing_is_unavailable_50db96))
                    BackHandler(enabled = trustedDocumentsOpen) {
                        if (trustedDocumentsState.preview != null) trustedDocuments?.closePreview() else trustedDocumentsOpen = false
                    }
                    val dashboardState = dashboard?.state?.collectAsStateWithLifecycle()?.value
                        ?: TrustedDashboardUiState(
                            loading = false,
                            error = UiText.Resource(R.string.hidden_root_the_people_you_support_can_t_be_loaded_right_now_721c05),
                        )
                    if (trustedChatOpen) {
                        BackHandler { trustedChatOpen = false }
                        Column(Modifier.fillMaxSize()) {
                            TextButton(
                                onClick = { trustedChatOpen = false },
                                modifier = Modifier.testTag("trustedChatBack"),
                            ) {
                                Text(stringResource(R.string.hidden_root_people_you_support_460542))
                            }
                            ChatScreen(
                                voiceContext = voiceChatContext(),
                                state = chatState,
                                onSendMessage = ::sendChatMessage,
                                onSelectThread = ::selectChatThread,
                                onSelectExpiry = { chatState = chatState.copy(selectedExpiry = it) },
                                onRefreshPairings = ::refreshMessagePairings,
                                onOpenContacts = { trustedChatOpen = false },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else if (trustedDocumentsOpen) {
                        DocumentsScreen(
                            state = trustedDocumentsState,
                            pendingUri = null,
                            onPick = {},
                            onImport = { _, _, _ -> },
                            onCreateInvite = {},
                            onAcceptInvite = {},
                            onRefresh = { trustedDocuments?.refresh() },
                            onShare = { _, _, _ -> },
                            onRevoke = {},
                            onPreview = {},
                            onPreviewShared = { trustedDocuments?.previewShared(it) },
                            onClosePreview = { trustedDocuments?.closePreview() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        TrustedDashboardScreen(
                            medicalAlertsContent = medicalAlertsContent?.let { content -> { back -> content(false, back) } },
                            state = dashboardState,
                            onRefresh = { dashboard?.refresh() },
                            onSelectPerson = { dashboard?.selectPerson(it) },
                            onAcknowledgeAlert = { dashboard?.acknowledgeAlert(it) },
                            onOpenDocuments = { trustedDocuments?.refresh(); trustedDocumentsOpen = true },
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
                        ?: SupportInboxUiState(isLoading = false, errorMessage = UiText.Resource(R.string.hidden_root_the_support_inbox_isn_t_available_right_now_a8fab2))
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
                        ?: DocumentsUiState(role = Role.ADMIN, error = UiText.Resource(R.string.hidden_root_document_sharing_is_unavailable_50db96))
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
                                Text(stringResource(R.string.hidden_root_admin_dashboard_f57fef))
                            }
                        }
                        TextButton(
                            onClick = {
                                documents?.closePreview()
                                documentsOpen = !documentsOpen
                            },
                            modifier = Modifier.testTag("staffDocuments"),
                        ) {
                            Text(if (documentsOpen) stringResource(R.string.hidden_root_support_inbox_7f9591) else stringResource(R.string.hidden_root_shared_documents_b21b1a))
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
                                onShare = { _, _, _ -> },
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
            if (screen == Screen.Dashboard && shakeVoiceNote != null) {
                ca.weeklydeals.app.ui.voice.ShakeVoiceNoteHost(
                    enabled = privateSettingsState.shakeVoiceNote,
                    session = shakeVoiceNote,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(12.dp),
                )
            }
            if (screen == Screen.Dashboard && alertState is SoundAlertState.Counting) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ca.weeklydeals.app.ui.components.QuickExitButton(onClick = ::exitToCover,
                        modifier = Modifier.align(androidx.compose.ui.Alignment.End).padding(16.dp))
                    AlertCountdownScreen(alertState, onCancelSoundAlert, {}, Modifier.weight(1f))
                }
            }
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
