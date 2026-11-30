package ca.weeklydeals.app.core

import android.content.Context
import android.database.SQLException
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.admin.AdminModule
import ca.weeklydeals.app.data.admin.AdminRepository
import ca.weeklydeals.app.data.auth.AdminMfaRepository
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthRepository
import ca.weeklydeals.app.data.auth.FirebaseAuthRepository
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.data.crypto.AlertCode
import ca.weeklydeals.app.data.crypto.AlertCodeSettings
import ca.weeklydeals.app.data.crypto.DuressConfig
import ca.weeklydeals.app.data.crypto.DuressConfigStore
import ca.weeklydeals.app.data.crypto.DuressPin
import ca.weeklydeals.app.data.crypto.DuressSetResult
import ca.weeklydeals.app.data.crypto.DuressSettings
import ca.weeklydeals.app.data.duress.ClipboardWiper
import ca.weeklydeals.app.data.duress.DecoySeeder
import ca.weeklydeals.app.data.duress.DecoyText
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.crypto.PendingAttempts
import ca.weeklydeals.app.data.crypto.PinOwner
import ca.weeklydeals.app.data.cart.CartRepository
import ca.weeklydeals.app.data.cart.CheckoutSession
import ca.weeklydeals.app.data.cart.CoverDatabase
import ca.weeklydeals.app.data.cart.RoomCartRepository
import ca.weeklydeals.app.data.deals.DealRepository
import ca.weeklydeals.app.data.deals.SharedPreferencesDealCache
import ca.weeklydeals.app.data.firebase.FirebaseSetup
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.LocalDataEraser
import ca.weeklydeals.app.data.location.AlertCanceller
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.data.location.AndroidLocationPermissions
import ca.weeklydeals.app.data.location.FusedLocationSource
import ca.weeklydeals.app.data.location.LiveLocationPublisher
import ca.weeklydeals.app.data.location.LocationAudience
import ca.weeklydeals.app.data.location.LocationModule
import ca.weeklydeals.app.data.location.LocationSharingControl
import ca.weeklydeals.app.data.location.LocationSharingService
import ca.weeklydeals.app.data.location.LocationViewer
import ca.weeklydeals.app.data.location.LocationViewerSource
import ca.weeklydeals.app.ui.dashboard.messagingContact
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.SecretAlertTrigger
import ca.weeklydeals.app.data.notifications.InboxSource
import ca.weeklydeals.app.data.notifications.PushRegistration
import ca.weeklydeals.app.data.notifications.SoundAlertNotifier
import ca.weeklydeals.app.data.onboarding.OnboardingRepository
import ca.weeklydeals.app.data.onboarding.RoomOnboardingRepository
import ca.weeklydeals.app.data.outbox.OutboxDatabase
import ca.weeklydeals.app.data.outbox.CloudOutboxSender
import ca.weeklydeals.app.data.outbox.OutboxKeyStore
import ca.weeklydeals.app.data.outbox.OutboxQueue
import ca.weeklydeals.app.data.outbox.OutboxScheduler
import ca.weeklydeals.app.data.outbox.OutboxSender
import ca.weeklydeals.app.data.outbox.entity.OutboxKind
import ca.weeklydeals.app.data.remote.AndroidConversationMessageCipher
import ca.weeklydeals.app.data.remote.CloudDataEraser
import ca.weeklydeals.app.data.remote.FirebaseAlertCanceller
import ca.weeklydeals.app.data.remote.FirebaseCallableInvoker
import ca.weeklydeals.app.data.remote.FirebaseCloudDataEraser
import ca.weeklydeals.app.data.satellite.AndroidNetworkCheck
import ca.weeklydeals.app.data.satellite.NetworkCheck
import ca.weeklydeals.app.data.satellite.SimulatedSatelliteChannel
import ca.weeklydeals.app.data.remote.FirebaseInboxDataSource
import ca.weeklydeals.app.data.remote.FirebaseLastSeenSharing
import ca.weeklydeals.app.data.remote.FirebaseLiveLocationDataSource
import ca.weeklydeals.app.data.remote.FirebaseResourceDataSource
import ca.weeklydeals.app.data.remote.FirebaseDealDataSource
import ca.weeklydeals.app.data.remote.FirebaseMessageDataSource
import ca.weeklydeals.app.data.remote.FirebasePairingDataSource
import ca.weeklydeals.app.data.remote.FirebasePushTokenRepository
import ca.weeklydeals.app.data.remote.FirebaseProfileSharing
import ca.weeklydeals.app.data.remote.FirebaseDocumentSharing
import ca.weeklydeals.app.data.remote.FirebaseSupportDataSource
import ca.weeklydeals.app.data.remote.FirebaseTrustedDashboardSource
import ca.weeklydeals.app.data.remote.FirebaseTrustedAlertSource
import ca.weeklydeals.app.data.remote.FirebaseTrustedLiveLocationSource
import ca.weeklydeals.app.data.remote.EscalationOrderSync
import ca.weeklydeals.app.data.remote.FirestoreWalletGateway
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.data.crypto.KeystoreWrapKeyProvider
import ca.weeklydeals.app.data.checkin.AndroidCheckInScheduler
import ca.weeklydeals.app.data.checkin.CheckInCoordinator
import ca.weeklydeals.app.data.checkin.CheckInNotifier
import ca.weeklydeals.app.data.checkin.EncryptedCheckInStore
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.DocumentRepository
import ca.weeklydeals.app.data.repository.MessageExpiry
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.data.repository.ProfileRepository
import ca.weeklydeals.app.data.repository.ResourceRepository
import ca.weeklydeals.app.data.repository.UnlockHistoryRepository
import ca.weeklydeals.app.data.sound.ListeningStatus
import ca.weeklydeals.app.data.sound.SoundAlertService
import ca.weeklydeals.app.data.sound.ListeningFeature
import ca.weeklydeals.app.data.sound.SoundAlertCountdown
import ca.weeklydeals.app.data.sound.SoundAlertState
import ca.weeklydeals.app.data.speech.AndroidSpeechDictation
import ca.weeklydeals.app.data.speech.SpeechDictation
import ca.weeklydeals.app.data.support.SupportGateway
import ca.weeklydeals.app.data.support.SupportStaffGateway
import ca.weeklydeals.app.data.trusted.LastSeenSharingGateway
import ca.weeklydeals.app.data.trusted.TrustedDashboardGateway
import ca.weeklydeals.app.data.trusted.TrustedVaultKeyStore
import ca.weeklydeals.app.ui.wallet.WalletGateway
import java.io.File
import java.util.Arrays
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Manual dependency injection: creates app-wide objects on first use. If Firebase is not
 * configured or fails to start, accounts are simply unavailable and the cover app works
 * as usual. Tests construct classes directly with fakes.
 *
 * The survivor's private data (design doc 3.3.4) only exists between [unlock] and [lock]:
 * [database] and every repository are null while the app is locked.
 */
class AppContainer(private val context: Context) {

    private val firebaseClients by lazy { FirebaseSetup.connect(context) }
    val medicalAlertFirestore get() = firebaseClients?.firestore
    val medicalAlertViewerUid get() = firebaseClients?.auth?.currentUser?.uid

    /** Public cover catalogue; its lightweight local cache contains no user-specific data. */
    val dealRepository: DealRepository by lazy {
        DealRepository(
            source = firebaseClients?.let { FirebaseDealDataSource(it.firestore) },
            cache = SharedPreferencesDealCache(
                context.getSharedPreferences(DEAL_CACHE_PREFS, Context.MODE_PRIVATE),
            ),
        )
    }

    /** Which cover shows while locked. Plain preferences, so it is readable before unlock. */
    val coverVariantStore: ca.weeklydeals.app.data.weather.CoverVariantStore by lazy {
        ca.weeklydeals.app.data.weather.CoverVariantStore(
            context.getSharedPreferences(ca.weeklydeals.app.data.weather.CoverVariantStore.PREFS_NAME, Context.MODE_PRIVATE),
        )
    }

    /** Public weather data for the weather cover; its cache is removed by Data Erase. */
    val weatherRepository: ca.weeklydeals.app.data.weather.WeatherRepository by lazy {
        ca.weeklydeals.app.data.weather.WeatherRepository(
            api = ca.weeklydeals.app.data.weather.HttpWeatherApi(),
            cache = ca.weeklydeals.app.data.weather.WeatherCache(
                context.getSharedPreferences(ca.weeklydeals.app.data.weather.CoverVariantStore.PREFS_NAME, Context.MODE_PRIVATE),
            ),
        )
    }

    /** The cover app's cart, in its own unencrypted store so it works before unlock (backlog #54). */
    val cartRepository: CartRepository by lazy {
        RoomCartRepository(CoverDatabase.open(context).cartDao)
    }

    /** Wipes what the private checkout browser stored (backlog #55). */
    val checkoutSession: CheckoutSession by lazy {
        CheckoutSession(context.getSharedPreferences(CheckoutSession.PREFS, Context.MODE_PRIVATE)) {
            CheckoutSession.wipeWebViewData(context)
        }
    }

    /** Wipes what the hidden app's private resource browser stored (#113). */
    val privateBrowserSession: ca.weeklydeals.app.ui.resources.PrivateBrowserSession by lazy {
        ca.weeklydeals.app.ui.resources.PrivateBrowserSession.forContext(context)
    }

    private val authRepository: AuthRepository by lazy {
        firebaseClients
            ?.let { clients ->
                FirebaseAuthRepository(
                    auth = clients.auth,
                    firestore = clients.firestore,
                    redeemTrustedInvite = { code ->
                        checkNotNull(firebasePairingDataSource) { "Firebase pairing is unavailable." }
                            .acceptInviteForTrustedSignup(code)
                    },
                )
            }
            ?: UnavailableAuthRepository
    }

    private val conversationCipher by lazy {
        firebaseClients?.let { clients ->
            AndroidConversationMessageCipher(context) { clients.auth.currentUser?.uid.orEmpty() }
        }
    }

    val firebasePairingDataSource: FirebasePairingDataSource?
        get() = realClients?.let { clients ->
            conversationCipher?.let { cipher ->
                // Functions fills the trusted dashboard's partner last-seen (#10) via listTrustedContactPairings.
                FirebasePairingDataSource(clients.firestore, clients.auth, cipher, clients.functions)
            }
        }

    val firebaseMessageDataSource: FirebaseMessageDataSource?
        get() = realClients?.let { clients ->
            conversationCipher?.let { cipher -> FirebaseMessageDataSource(clients.firestore, clients.auth, cipher) }
        }

    val offlineHandoff by lazy {
        conversationCipher?.let { cipher -> firebasePairingDataSource?.let { pairs ->
            ca.weeklydeals.app.data.remote.OfflineHandoff(cipher, pairs) { firebaseClients?.auth?.currentUser?.uid.orEmpty() }
        } }
    }

    val sharedEntryStore by lazy {
        firebaseClients?.let { clients ->
            val cipher = conversationCipher ?: return@let null
            val pairing = firebasePairingDataSource ?: return@let null
            ca.weeklydeals.app.data.remote.SharedEntryStore(
                clients.firestore, clients.auth, cipher, pairing, FirebaseCallableInvoker(clients.functions),
            ) {
                contactRepository
            }
        }
    }

    val authManager: AuthManager by lazy { AuthManager(authRepository) }

    /** The in-app notifications (#7); read only by the unlocked dashboard. */
    val inboxSource: InboxSource?
        get() = realClients?.let { clients -> FirebaseInboxDataSource(clients.firestore, clients.auth) }

    /** Null when pushes are unavailable (emulators, or no sender ID configured). */
    private val pushRegistration: PushRegistration? by lazy {
        firebaseClients?.let { clients ->
            clients.messaging?.let { messaging ->
                PushRegistration(FirebasePushTokenRepository(clients.firestore, messaging))
            }
        }
    }

    @Volatile
    private var pushRegistrationStarted = false

    /** Starts Firebase if it is configured; the push service needs it in a fresh process. */
    fun connectFirebase(): Boolean = firebaseClients != null

    /** Keeps this device's push token registered to the signed-in account. Safe to call repeatedly. */
    @Synchronized
    fun startPushRegistration() {
        if (pushRegistrationStarted) return
        val registration = pushRegistration ?: return
        pushRegistrationStarted = true
        appScope.launch { registration.follow(authManager.authState) }
    }

    /** Called by the push service when FCM issues a new token. */
    fun onNewPushToken(token: String) {
        val registration = pushRegistration ?: return
        startPushRegistration()
        appScope.launch { registration.onNewToken(token) }
    }
    val voiceMessagingService: ca.weeklydeals.app.data.voice.VoiceMessagingService?
        get() = realClients?.let { clients -> clients.storage?.let { storage ->
            ca.weeklydeals.app.data.voice.VoiceMessagingService(storage, clients.auth, File(context.noBackupFilesDir, "voice_pending"))
        } }

    val profileSharing: FirebaseProfileSharing?
        get() = realClients?.let { FirebaseProfileSharing(it.firestore, it.auth) }

    val documentSharing: FirebaseDocumentSharing?
        get() = realClients?.let { clients ->
            val storage = clients.storage ?: return@let null
            conversationCipher?.let { cipher ->
                FirebaseDocumentSharing(clients.functions, clients.firestore, storage, clients.auth, cipher, firebasePairingDataSource)
            }
        }

    /** One data source serves both the survivor and the staff side of support (#34). */
    private val supportDataSource: FirebaseSupportDataSource? by lazy {
        firebaseClients?.let { clients -> FirebaseSupportDataSource(clients.firestore, clients.functions) }
    }

    /** The survivor's anonymous support chat (#34); null when Firebase is unavailable. */
    val supportGateway: SupportGateway? get() = supportDataSource

    /** The admin support inbox (#34); null when Firebase is unavailable. */
    val supportStaffGateway: SupportStaffGateway? get() = supportDataSource

    /** The trusted person's dashboard (#10, #31.3). */
    val trustedDashboardGateway: TrustedDashboardGateway?
        get() = firebasePairingDataSource?.let { pairing ->
            profileSharing?.let { sharing -> FirebaseTrustedDashboardSource(pairing, sharing,
                firebaseClients?.let { FirebaseTrustedAlertSource(it.firestore, it.auth) { id ->
                    val data = FirebaseCallableInvoker(it.functions).call("acknowledgeAlert", mapOf("alertId" to id)) as? Map<*, *>
                    if (data?.get("acknowledged") == true) ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult.Acknowledged
                    else ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult.Unavailable
                } },
                firebaseClients?.let { FirebaseTrustedLiveLocationSource(it.firestore) }) }
        }

    /** The survivor's opt-in last-seen sharing (#31.3); off by default on the server. */
    val lastSeenSharing: LastSeenSharingGateway?
        get() = firebaseClients?.let { FirebaseLastSeenSharing(it.functions) }

    /** Admin TOTP enrollment and sign-in (backlog 35.1). */
    val adminMfaRepository: AdminMfaRepository by lazy { AdminModule.createMfaRepository(firebaseClients) }

    /** Admin dashboard data (backlog 35.2-35.5); Security Rules allow it to admins only. */
    val adminRepository: AdminRepository by lazy { AdminModule.createRepository(firebaseClients) }

    /** Check-in intakes and the staff queue (#127): Firestore when Firebase is configured, else the fictional fake. */
    val intakeRepository: ca.weeklydeals.app.data.checkin.IntakeRepository by lazy {
        firebaseClients?.let { clients ->
            ca.weeklydeals.app.data.checkin.FirestoreIntakeRepository(clients.firestore, { clients.auth.currentUser?.uid })
        } ?: ca.weeklydeals.app.data.checkin.FakeIntakeRepository()
    }

    val assistantGateway by lazy { firebaseClients?.let { ca.weeklydeals.app.data.remote.FirebaseAssistantGateway(it.functions) } }

    /** "Talk it through" via the talkItThrough function (#135); null without Firebase, which hides the chat. */
    val supportChatClient by lazy { firebaseClients?.let { ca.weeklydeals.app.data.supportchat.CloudSupportChatClient(it.functions) } }

    private val callableInvoker by lazy { firebaseClients?.let { FirebaseCallableInvoker(it.functions) } }

    private val liveLocationSource by lazy { callableInvoker?.let(::FirebaseLiveLocationDataSource) }

    /** Uploads to `liveLocations` through Cloud Functions (backlog 3.4); null without Firebase. */
    val liveLocationPublisher: LiveLocationPublisher? get() = liveLocationSource

    private val _locationSharing = MutableStateFlow(false)

    /** Only [LocationSharingService] reports here whether it is sharing (57.3). */
    fun setLocationSharing(on: Boolean) {
        _locationSharing.value = on
    }

    /** Background sharing and the saved audience (#57), for the sharing screen. */
    val locationSharingControl: LocationSharingControl = object : LocationSharingControl {
        override val sharing: StateFlow<Boolean> = _locationSharing.asStateFlow()

        override suspend fun audience(): LocationAudience = privateSettingsStore.locationAudience()

        override suspend fun saveAudience(audience: LocationAudience) = privateSettingsStore.setLocationAudience(audience)

        override fun start() = LocationSharingService.start(context)

        override fun stop() = LocationSharingService.stop(context)
    }

    /**
     * The survivor's paired trusted people with their saved contact names (#57); null without
     * Firebase. Names come from the encrypted contacts, so the list is read after unlock.
     */
    val locationViewerSource: LocationViewerSource?
        get() = firebasePairingDataSource?.let { pairing ->
            LocationViewerSource {
                val contacts = contactRepository?.observeAll()?.first().orEmpty()
                pairing.listPairings().map { paired ->
                    val name = messagingContact(paired, contacts)?.name?.takeIf(String::isNotBlank)
                    LocationViewer(
                        uid = paired.partnerUid,
                        label = name ?: context.getString(R.string.hidden_root_contact_1_s_9898ae, paired.partnerUid.takeLast(4)),
                    )
                }.distinctBy(LocationViewer::uid)
            }
        }

    /**
     * The sandbox wallet ledger (backlog 46.2); null without Firebase, when the wallet screen keeps
     * its in-memory sandbox. Created only by the unlocked dashboard, so it is read only after unlock.
     */
    val walletGateway: WalletGateway?
        get() = realClients?.let { clients ->
            callableInvoker?.let { FirestoreWalletGateway(clients.firestore, clients.auth, it) }
        }

    /** Deletes the survivor's cloud data through Cloud Functions (13.3); null without Firebase. */
    private val cloudDataEraser: CloudDataEraser? by lazy {
        callableInvoker?.let { FirebaseCloudDataEraser(it) { currentUid() != null } }
    }

    /** The signed-in account, stored with each outbox item (22.3); null without Firebase or signed out. */
    private fun currentUid(): String? = firebaseClients?.auth?.currentUser?.uid

    /** Which networks the phone has; decides when the simulated satellite channel is used (47.2). */
    private val networkCheck: NetworkCheck by lazy { AndroidNetworkCheck(context) }

    /**
     * Queues SOS alerts and chat messages until there is a connection (backlog 22.3). Without a
     * cell network an SOS also queues a compact copy for the simulated satellite channel (47.2).
     */
    val outboxQueue: OutboxQueue by lazy {
        OutboxQueue({ outboxDatabase.outboxDao }, ::currentUid, OutboxScheduler(context)::enqueue,
            medicalForAlert = { preparation?.medicalForAlert() },
            needsSatellite = { networkCheck.current().needsSatellite },
            satelliteMessage = { privateSettingsStore.sosMessage() })
    }

    /** Distress alerts go through the outbox; null without Firebase, which could never deliver them. */
    val sosQueue: SosQueue? get() = firebaseClients?.let { outboxQueue }

    val checkIns: CheckInCoordinator by lazy {
        CheckInCoordinator(
            EncryptedCheckInStore(File(context.noBackupFilesDir, EncryptedCheckInStore.FILE_NAME), KeystoreWrapKeyProvider(context)),
            AndroidCheckInScheduler(context), CheckInNotifier(context), ::currentUid,
            lastLocation = { locationRepository?.lastKnown() },
            queueSos = { id, reading, uid -> outboxQueue.queueForOwner(id, reading, uid) },
        ).also { coordinator ->
            appScope.launch {
                authManager.authState.collect { state ->
                    val uid = when (state) {
                        is AuthState.SignedIn -> state.uid
                        is AuthState.RoleUnavailable -> state.uid
                        is AuthState.MissingRole -> state.uid
                        AuthState.SignedOut -> null
                    }
                    runCatching { coordinator.accountChanged(uid) }
                }
            }
        }
    }


    /** The survivor's open alerts and false-alarm cancellation (15.2); null without Firebase. */
    // One instance: the Share location screen keys its view model on this object's identity.
    val alertCanceller: AlertCanceller? by lazy {
        firebaseClients?.let { clients ->
            callableInvoker?.let { FirebaseAlertCanceller(clients.firestore, clients.auth, it) }
        }
    }

    /** Delivers outbox items from `OutboxWorker`, also while the app is locked or closed (22.3). */
    val outboxSender: OutboxSender by lazy {
        CloudOutboxSender(::currentUid, { callableInvoker }, { firebaseMessageDataSource },
            satellite = { callableInvoker?.let { SimulatedSatelliteChannel({ it }, networkCheck) } })
    }

    /** Wraps the database key under the Privacy PIN and the device Keystore (design doc 3.3.4). */
    val keyManager: KeyManager by lazy { KeyManager(context) }

    /** Shake-to-record (#123). Saves into the encrypted vault; never in decoy mode. */
    val shakeVoiceNote = ca.weeklydeals.app.ui.voice.ShakeVoiceNoteSession(context) { if (decoy) null else documents }

    val privateSettingsStore by lazy {
        PrivateSettingsStore(File(context.noBackupFilesDir, PrivateSettingsStore.FILE_NAME), KeystoreWrapKeyProvider(context))
    }

    /** Encrypted store for co-design review session answers (story #109). Isolated in decoy mode. */
    private val encryptedCoDesignStore by lazy {
        ca.weeklydeals.app.data.codesign.EncryptedCoDesignStore(
            File(context.noBackupFilesDir, ca.weeklydeals.app.data.codesign.EncryptedCoDesignStore.FILE_NAME),
            KeystoreWrapKeyProvider(context),
        )
    }

    private var decoyCoDesignStore = ca.weeklydeals.app.data.codesign.InMemoryCoDesignStore()

    val coDesignStore: ca.weeklydeals.app.data.codesign.CoDesignSessionStore =
        object : ca.weeklydeals.app.data.codesign.CoDesignSessionStore {
            override suspend fun load() = if (decoy) decoyCoDesignStore.load() else encryptedCoDesignStore.load()
            override suspend fun save(answers: ca.weeklydeals.app.data.codesign.CoDesignAnswers) =
                if (decoy) decoyCoDesignStore.save(answers) else encryptedCoDesignStore.save(answers)
            override suspend fun clear() = if (decoy) decoyCoDesignStore.clear() else encryptedCoDesignStore.clear()
        }

    /** On-device speech to text for the real app (#49). */
    val speechDictation: SpeechDictation by lazy { AndroidSpeechDictation(context) }

    suspend fun verifyPrivacyPin(pin: String): Boolean = passcodeGate.verifyPin(pin)

    /** The hidden `#` + six digits entry of the cover search box, with its brute-force lockout. */
    val passcodeGate: PasscodeGate by lazy { PasscodeGate(keyManager, attempts = pendingAttempts, alertCode = alertCode, duressPin = duressPin, duressConfig = duressConfigStore) }

    /** The duress PIN (story 92), checked by [passcodeGate] on the cover while locked. */
    private val duressPin: DuressPin by lazy {
        DuressPin(keyManager.gateFile.resolveSibling(DuressPin.FILE_NAME), keyManager.wrapKeys)
    }

    /** Silent-alert switch and decoy names, readable while locked for the same reason. */
    private val duressConfigStore: DuressConfigStore by lazy {
        DuressConfigStore(keyManager.gateFile.resolveSibling(DuressConfigStore.FILE_NAME), keyManager.wrapKeys)
    }

    /** The duress PIN as Settings sees it (story 92). In decoy mode, stays in memory and never reveals or edits the real duress config. */
    val duressSettings: DuressSettings = object : DuressSettings {
        override suspend fun isSet(): Boolean =
            if (decoy) decoyDuressSet else withContext(Dispatchers.IO) { duressPin.isSet() }

        override suspend fun set(pin: String): DuressSetResult {
            if (decoy) {
                decoyDuressSet = true
                return DuressSetResult.Saved
            }
            return withContext(Dispatchers.Default) {
                try {
                    // Never the Privacy PIN or the alert code: the gate would route one of them first.
                    val unlocked = keyManager.unlock(pin)
                    if (unlocked != null) {
                        Arrays.fill(unlocked, 0)
                        return@withContext DuressSetResult.SameAsPrivacyPin
                    }
                    if (alertCode.matches(pin)) return@withContext DuressSetResult.SameAsAlertCode
                    duressPin.set(pin)
                    DuressSetResult.Saved
                } catch (e: Exception) {
                    DuressSetResult.Failed
                }
            }
        }

        override suspend fun clear() {
            if (decoy) {
                decoyDuressSet = false
                return
            }
            withContext(Dispatchers.IO) { duressPin.clear() }
        }

        override suspend fun config(): DuressConfig =
            if (decoy) decoyDuressConfig else withContext(Dispatchers.IO) { duressConfigStore.read() }

        override suspend fun saveConfig(config: DuressConfig): Boolean {
            if (decoy) {
                decoyDuressConfig = config.cleaned()
                return true
            }
            return withContext(Dispatchers.IO) {
                try {
                    duressConfigStore.write(config)
                    true
                } catch (e: Exception) {
                    false
                }
            }
        }
    }

    /** True while the decoy space is open (story 92); cloud-backed features are switched off then. */
    @Volatile
    private var decoy = false
    /** True while the pretend (duress) space is open; the dashboard then hides every safety tile. */
    val inDecoySpace: Boolean get() = decoy
    @Volatile
    private var decoyDuressSet = false
    @Volatile
    private var decoyDuressConfig = DuressConfig()
    @Volatile
    private var decoyAlertSet = false

    /** The cloud clients, except in the decoy space, which must never show or change real data. */
    private val realClients get() = if (decoy) null else firebaseClients

    /**
     * Opens the decoy space (story 92) in place of [unlock]. The real encrypted database is not
     * opened and its key is never derived. A separate in-memory [DealsDatabase] is seeded with
     * harmless content and wired through the same repositories, so every screen behaves as usual;
     * writes stay in that store and vanish on [lock]. Blocking: call off the main thread.
     */
    fun unlockDecoy(decoyText: DecoyText = decoyText()) {
        lock()
        val db = DealsDatabase.openInMemory(context)
        decoy = true
        database = db
        runBlocking { DecoySeeder(db, decoyText).seed(duressConfigStore.read()) }
        preparation = ca.weeklydeals.app.data.repository.PreparationRepository(db.preparationDao)
        contacts = ContactRepository(db.contactDao)
        notes = NoteRepository(db.noteDao)
        profiles = ProfileRepository(db.profileDao)
        onboarding = RoomOnboardingRepository(db.onboardingDao, profiles!!, contacts!!)
        messages = MessageRepository(db.conversationDao, db.messageDao)
        // Documents are encrypted files; in the decoy they go to a cache folder that lock() deletes.
        documents = DocumentRepository(
            documentDao = db.documentDao,
            keysetDao = db.documentKeysetDao,
            docsDir = File(context.cacheDir, DECOY_DOCS_DIR),
        )
        location = LocationModule.create(context, db)
        nearby = ca.weeklydeals.app.data.nearby.NearbyModule.create(context, db)
        // No login history is read or written, and queued wrong-code times stay for the real unlock.
        unlockHistory = UnlockHistoryRepository(db.unlockAttemptDao)
        val seeded = ResourceRepository(db.resourceDao, directory = null)
        resources = seeded
        runBlocking { seeded.seedDefaults() }
    }

    private fun decoyText() = DecoyText(
        defaultContactNames = listOf(R.string.duress_default_contact_1, R.string.duress_default_contact_2).map(context::getString),
        defaultNoteTitles = listOf(R.string.duress_default_note_1, R.string.duress_default_note_2, R.string.duress_default_note_3)
            .map(context::getString),
        relationships = listOf(R.string.duress_decoy_relationship_1, R.string.duress_decoy_relationship_2, R.string.duress_decoy_relationship_3)
            .map(context::getString),
        noteBodies = listOf(R.string.duress_decoy_note_body_1, R.string.duress_decoy_note_body_2, R.string.duress_decoy_note_body_3)
            .map(context::getString),
        planSafePlace = context.getString(R.string.duress_decoy_plan_place),
        planTransport = context.getString(R.string.duress_decoy_plan_transport),
        planNotes = context.getString(R.string.duress_decoy_plan_notes),
    )
    /** The secret emergency alert code (backlog 12.1), checked by [passcodeGate] on the cover. */
    private val alertCode: AlertCode by lazy {
        AlertCode(keyManager.gateFile.resolveSibling(AlertCode.FILE_NAME), keyManager.wrapKeys)
    }

    /** The emergency alert code as the real app's Settings sees it (12.1). Isolated in decoy mode. */
    val alertCodeSettings: AlertCodeSettings = object : AlertCodeSettings {
        override suspend fun isSet(): Boolean =
            if (decoy) decoyAlertSet else withContext(Dispatchers.IO) { alertCode.isSet() }

        // Never the Privacy PIN: the gate checks the alert code first, so the PIN would stop
        // unlocking. The check is one PBKDF2 derivation, so it runs off the main thread.
        override suspend fun set(code: String): Boolean {
            if (decoy) {
                decoyAlertSet = true
                return true
            }
            return withContext(Dispatchers.Default) {
                val unlocked = keyManager.unlock(code)
                if (unlocked != null) {
                    Arrays.fill(unlocked, 0)
                    return@withContext false
                }
                // The duress PIN is checked right after this code; the two must stay different.
                if (duressPin.matches(code)) return@withContext false
                alertCode.set(code)
                true
            }
        }

        override suspend fun clear() {
            if (decoy) {
                decoyAlertSet = false
                return
            }
            withContext(Dispatchers.IO) { alertCode.clear() }
        }

        // Also true for the duress PIN: Change and Reset PIN refuse any code the cover gate treats specially.
        override suspend fun isAlertCode(pin: String): Boolean =
            if (decoy) false else withContext(Dispatchers.IO) { alertCode.matches(pin) || duressPin.matches(pin) }
    }

    /**
     * The cover saw the alert code (12.2): queue an SOS in the background. It outlives the screen
     * and never touches the locked database.
     */
    fun triggerSecretAlert() {
        appScope.launch { secretAlertTrigger().trigger() }
    }

    private fun secretAlertTrigger() = SecretAlertTrigger(
        sos = { sosQueue },
        source = FusedLocationSource(context),
        permissions = AndroidLocationPermissions(context),
    )

    /**
     * Sound-triggered SOS (11.3): a detection starts a cancellable countdown, shown only as a
     * cover-worded notification, then sends the same SOS as the alert code. If notifications are
     * off, the countdown still runs and the alert is still sent.
     */
    private val soundAlert: SoundAlertCountdown by lazy {
        SoundAlertCountdown(appScope, send = { secretAlertTrigger().trigger() }).also { countdown ->
            val notifier = SoundAlertNotifier(context)
            appScope.launch {
                countdown.state.collect { state ->
                    if (state is SoundAlertState.Counting) notifier.show(state.endsAtMillis) else notifier.hide()
                }
            }
        }
    }

    /** Called by the sound detector (11.2) when it hears a gunshot, glass breaking or a crash. */
    fun onEmergencySoundDetected(): Boolean = soundAlert.onSoundDetected()

    /**
     * Called when the survivor's trigger phrase is heard (39.3). It starts the same cancellable
     * countdown as a sound (39.4), so a false trigger can be cancelled with "Not interested", and a
     * sound and the phrase heard together start one countdown.
     */
    fun onVoiceTriggerDetected(): Boolean = soundAlert.onSoundDetected()

    /** "Not interested" on the countdown notification. */
    fun cancelSoundAlert(): Boolean = soundAlert.cancel()

    val soundAlertState get() = soundAlert.state

    private val _soundListening = MutableStateFlow(ListeningStatus.Off)

    /** Whether [SoundAlertService] is listening (11.2); private Settings shows it. */
    val soundListening: StateFlow<ListeningStatus> = _soundListening.asStateFlow()

    /** Only [SoundAlertService] reports its status here. */
    fun setSoundListening(status: ListeningStatus) {
        _soundListening.value = status
    }

    private val _phraseListening = MutableStateFlow(ListeningStatus.Off)

    /** Whether [SoundAlertService] is listening for the trigger phrase (39.3); private Settings shows it. */
    val phraseListening: StateFlow<ListeningStatus> = _phraseListening.asStateFlow()

    /** Only [SoundAlertService] reports its status here. */
    fun setPhraseListening(status: ListeningStatus) {
        _phraseListening.value = status
    }

    /** Times of wrong codes, queued by [passcodeGate] until [unlock] records them (#17). */
    private val pendingAttempts: PendingAttempts by lazy {
        PendingAttempts(keyManager.gateFile.resolveSibling(PendingAttempts.FILE_NAME), keyManager.wrapKeys)
    }

    /**
     * The encrypted upload queue. It is independent of the PIN gate so queued SOS alerts can be
     * flushed while the app is locked; see [OutboxKeyStore] for why its key has no PIN.
     */
    val outboxDatabase: OutboxDatabase
        get() = synchronized(outboxLock) {
            openOutbox ?: OutboxDatabase.open(context, OutboxKeyStore.key(context)).also { openOutbox = it }
        }

    /** Opened on first use, and again after [eraseLocalData] deleted it. */
    private var openOutbox: OutboxDatabase? = null
    private val outboxLock = Any()

    private fun closeOutbox() {
        OutboxScheduler(context).cancel()
        synchronized(outboxLock) {
            openOutbox?.close()
            openOutbox = null
        }
    }

    /** Background work that must outlive a screen, such as seeding defaults after [unlock]. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The SQLCipher database; null while the app is locked, which is the whole point of the gate. */
    var database: DealsDatabase? = null
        private set

    /** The key [database] was opened with; SQLCipher reads it lazily, so it lives until [lock]. */
    private var databaseKey: ByteArray? = null
    private var seeding: Job? = null

    /** Sends the contact ranking to the server while unlocked (45.2); stopped by [lock]. */
    private var escalationSync: Job? = null
    private var expiring: Job? = null

    private var preparation: ca.weeklydeals.app.data.repository.PreparationRepository? = null
    val preparationRepository get() = preparation
    private var chapter: ca.weeklydeals.app.data.chapter.ChapterRepository? = null
    /** Unlocked-only Next Chapter store (`chapter_state.bin`); null while locked. */
    val chapterRepository: ca.weeklydeals.app.data.chapter.ChapterRepository? get() = chapter
    private var contacts: ContactRepository? = null
    private var notes: NoteRepository? = null
    private var profiles: ProfileRepository? = null
    private var onboarding: OnboardingRepository? = null
    private var messages: MessageRepository? = null
    private var documents: DocumentRepository? = null
    private var resources: ResourceRepository? = null
    private var location: LocationRepository? = null
    private var nearby: ca.weeklydeals.app.data.nearby.NearbyServices? = null
    private var unlockHistory: UnlockHistoryRepository? = null

    /** Null while locked. */
    val contactRepository: ContactRepository? get() = contacts

    /** Null while locked. */
    val noteRepository: NoteRepository? get() = notes

    /** The login history (#17). Null while locked. */
    val unlockHistoryRepository: UnlockHistoryRepository? get() = unlockHistory

    /** Null while locked. */
    val profileRepository: ProfileRepository? get() = profiles

    /** Staged onboarding (#56); survivor store only, null while locked. */
    val onboardingRepository: OnboardingRepository? get() = onboarding

    /** Null while locked. */
    val messageRepository: MessageRepository? get() = messages

    /** Null while locked. */
    val documentRepository: DocumentRepository? get() = documents

    /** Null while locked. */
    val resourceRepository: ResourceRepository? get() = resources

    /** Null while locked: the last known fix lives in the encrypted database (backlog 3.3). */
    val locationRepository: LocationRepository? get() = location

    /** Nearby hospitals and police (#48); null while locked, as its cache is in the encrypted database. */
    val nearbyServices: ca.weeklydeals.app.data.nearby.NearbyServices? get() = nearby

    /**
     * Creates the Privacy PIN for a brand-new install: [keyManager] wraps a fresh database key
     * under [pin]. Returns false when a PIN already exists, in which case nothing at all is
     * touched.
     *
     * Creating a second account must never rewrap the key. Create Account is reachable from the
     * cover app and sign-out is there too, so rewrapping would leave the survivor's notes,
     * documents and archived evidence permanently unreadable while handing the PIN to whoever
     * holds the phone. Re-entering the same PIN on a new install is a no-op too.
     * Changing an existing PIN is [changePin]; only the account recorded here as the PIN's owner
     * can reset a forgotten one with [resetForgottenPin].
     *
     * Call while locked and off the main thread (PBKDF2, 600k iterations).
     */
    fun setUpPin(pin: String): Boolean {
        if (keyManager.isSetUp()) return false
        firebaseClients?.auth?.currentUser?.uid?.let(pinOwner::record)
        keyManager.setUp(pin)
        return true
    }

    /** The account allowed to reset a forgotten PIN (#42). */
    private val pinOwner: PinOwner by lazy { PinOwner(keyManager.gateFile.resolveSibling(PinOwner.FILE_NAME)) }

    /**
     * Change Passcode (#42): the same database key, now under [newPin]. False for a wrong
     * [currentPin], which counts as a failed attempt; see [PasscodeGate.changePin].
     * In decoy mode this never touches the real Privacy PIN.
     */
    suspend fun changePin(currentPin: String, newPin: String): Boolean =
        if (decoy) false else passcodeGate.changePin(currentPin, newPin)

    /**
     * Forgotten PIN (#42). [uid] must come from a password check of the signed-in account. When
     * a PIN exists, only the account that set it may reset it, because the reset erases everything
     * the old PIN protected: that key cannot be recovered without the PIN (design doc 3.3.4).
     * Then [newPin] gets a fresh, empty store. With no PIN yet (a survivor signing in on a new
     * phone) this sets the first one. Returns false, touching nothing, for another account.
     *
     * The outbox keeps any queued SOS alert: its key is not tied to the PIN.
     */
    suspend fun resetForgottenPin(uid: String, newPin: String): Boolean {
        val allowed = withContext(Dispatchers.IO) {
            (!keyManager.isSetUp() || pinOwner.isOwner(uid)).also { if (it) pinOwner.record(uid) }
        }
        if (!allowed) return false
        runCatching { checkIns.clear() }
        // Reached from the cover, so normally already locked; the files must be closed to delete.
        lock()
        passcodeGate.reset(newPin, ::eraseSurvivorStore)
        return true
    }

    /**
     * Data Erase in the cloud (13.3): call before [eraseLocalData], while still signed in. True when
     * the cloud data is gone or there is none to erase (no Firebase, signed out); false when it could
     * not be deleted, e.g. offline. Never throws, and gives up after the callable timeout.
     */
    suspend fun eraseCloudData(): Boolean {
        if (decoy) return true
        runCatching { checkIns.clear() }
        return cloudDataEraser?.erase() ?: true
    }

    /**
     * Data Erase on the phone (13.2): everything [LocalDataEraser] lists, then sign-out. The app
     * is then like a fresh install, apart from the public deal cache. Cloud data (13.3) must be
     * deleted first, while still signed in. Returns true when every step succeeded.
     * In decoy mode, only locks and discards the decoy store — never touches real data.
     */
    suspend fun eraseLocalData(): Boolean = withContext(Dispatchers.IO) {
        if (decoy) {
            lock()
            return@withContext true
        }
        // Stop listening first, so no sound or phrase can start a new countdown during the wipe.
        ListeningFeature.entries.forEach { feature ->
            runCatching { SoundAlertService.stop(context, feature) }
        }
        // Cloud data, including the shared position, is deleted first (13.3); stop the updates too.
        runCatching { LocationSharingService.stop(context) }
        cancelSoundAlert()
        // Court-date reminders can only be listed while the chapter state is readable, so cancel them before locking.
        runCatching {
            val scheduler = ca.weeklydeals.app.data.reminders.PrivateReminderScheduler(context)
            chapter?.state?.value?.let { ca.weeklydeals.app.data.reminders.CourtDateReminders.idsToCancel(it) }
                ?.forEach { scheduler.cancel(it) }
        }
        runCatching { checkIns.clear() } // The eraser below still removes a damaged timer file/key.
        lock()
        LocalDataEraser(
            context = context,
            docsDir = File(context.filesDir, DOCS_DIR),
            closeOutbox = ::closeOutbox,
            signOut = authManager::signOut,
        ).erase().also { privateSettingsStore.forgetInMemory() }
    }

    /** Deletes what only the PIN-wrapped key can read: the survivor database and documents. */
    private fun eraseSurvivorStore() {
        context.deleteDatabase(DealsDatabase.FILE_NAME)
        File(context.filesDir, DOCS_DIR).deleteRecursively()
    }

    /**
     * Opens the encrypted database with the [key] returned by the passcode gate and builds every
     * repository on it. The container takes ownership of [key] and zero-fills it in [lock].
     * The default Alberta resources are seeded in the background; `seedDefaults` only inserts
     * missing defaults, so repeating it on every unlock preserves cached updates.
     */
    fun unlock(key: ByteArray) {
        lock()
        val db = DealsDatabase.open(context, key)
        database = db
        databaseKey = key
        chapter = ca.weeklydeals.app.data.chapter.ChapterRepository(
            ca.weeklydeals.app.data.chapter.ChapterStore(
                File(context.filesDir, ca.weeklydeals.app.data.chapter.ChapterStore.FILE_NAME),
                key,
            ),
        )
        preparation = ca.weeklydeals.app.data.repository.PreparationRepository(db.preparationDao)
        expireMessages(db)
        contacts = ContactRepository(db.contactDao)
        notes = NoteRepository(db.noteDao)
        profiles = ProfileRepository(db.profileDao)
        onboarding = RoomOnboardingRepository(db.onboardingDao, profiles!!, contacts!!)
        messages = MessageRepository(db.conversationDao, db.messageDao).also(::showRefusedMessages)
        documents = DocumentRepository(
            documentDao = db.documentDao,
            keysetDao = db.documentKeysetDao,
            docsDir = File(context.filesDir, DOCS_DIR),
        )
        location = ca.weeklydeals.app.data.checkin.CheckInLocationRepository(
            LocationModule.create(context, db), checkIns, currentUid())
        nearby = ca.weeklydeals.app.data.nearby.NearbyModule.create(context, db)
        unlockHistory = UnlockHistoryRepository(db.unlockAttemptDao).also(::recordUnlock)
        val seeded = ResourceRepository(db.resourceDao, directory = firebaseClients?.let { FirebaseResourceDataSource(it.firestore) })
        resources = seeded
        seeding = appScope.launch {
            try {
                seeded.seedDefaults()
            } catch (e: IllegalStateException) {
                // lock() closed the database mid-seed; the next unlock seeds again.
            } catch (e: SQLException) {
                // lock() zero-filled the key before SQLCipher's lazy open read it; same as above.
            }
        }
        escalationSync = callableInvoker?.let { invoker ->
            appScope.launch {
                EscalationOrderSync(invoker) { currentUid() != null }.syncFrom(db.contactDao.observeAll())
            }
        }
        val sharing = lastSeenSharing
        if (sharing != null) {
            appScope.launch {
                try {
                    sharing.recordUnlock()
                } catch (e: Exception) {
                    // Last-seen is best effort and must never affect unlocking.
                }
            }
        }
    }

    /**
     * Opens the trusted person's store (`trusted.db`, #10) with the Keystore-only key from
     * [TrustedVaultKeyStore]; trusted accounts skip the PIN gate (design doc 3.2.4). Only the
     * message, profile and contact repositories are built: no resources, notes or documents.
     * Like [unlock], the key is kept until [lock] closes the database and zero-fills it.
     * Blocking: call off the main thread.
     */
    fun unlockTrustedVault() {
        lock()
        val key = TrustedVaultKeyStore.key(context)
        val db = try {
            DealsDatabase.open(context, key, DealsDatabase.TRUSTED_FILE_NAME)
        } catch (e: Exception) {
            Arrays.fill(key, 0)
            throw e
        }
        database = db
        databaseKey = key
        expireMessages(db)
        contacts = ContactRepository(db.contactDao)
        profiles = ProfileRepository(db.profileDao)
        messages = MessageRepository(db.conversationDao, db.messageDao)
    }

    /**
     * Disappearing messages (18.3): deletes those that expired while locked before any
     * repository can read them, then each one at its expiry until [lock]. Best effort, like
     * [recordUnlock]: a failure here must never stop the app from opening.
     */
    private fun expireMessages(db: DealsDatabase) {
        val expiry = MessageExpiry(db.messageDao.observeNextExpiry(), db.messageDao::deleteExpired)
        try {
            expiry.sweepNow()
        } catch (e: RuntimeException) {
            // The running sweeper below retries at the next expiry.
        }
        expiring = expiry.start(appScope)
    }

    /**
     * Closes the database, drops every repository and zero-fills the key. Quick exit and
     * backgrounding both call this, and must leave nothing readable in memory. Safe to call
     * while already locked.
     */
    fun lock() {
        // Save any shake recording while the vault is still open (#123).
        shakeVoiceNote.flushForLock()
        // Whatever the survivor copied while the app was open must not outlive it (rule 13).
        if (database != null) ClipboardWiper(context).wipe()
        escalationSync?.cancel()
        escalationSync = null
        seeding?.cancel()
        seeding = null
        expiring?.cancel()
        expiring = null
        contacts = null
        notes = null
        profiles = null
        onboarding = null
        messages = null
        documents = null
        resources = null
        location = null
        nearby = null
        unlockHistory = null
        database?.close()
        preparation = null
        chapter?.close()
        chapter = null
        database = null
        databaseKey?.let { Arrays.fill(it, 0) }
        databaseKey = null
        if (decoy) {
            // The in-memory decoy store went away with close(); remove any decoy files too.
            File(context.cacheDir, DECOY_DOCS_DIR).deleteRecursively()
            decoyDuressSet = false
            decoyDuressConfig = DuressConfig()
            decoyAlertSet = false
            decoyCoDesignStore = ca.weeklydeals.app.data.codesign.InMemoryCoDesignStore()
            decoy = false
        }
    }

    /**
     * Messages the server refused for good while the app was locked turn "Not sent" in their chat
     * (design doc 3.3.4) and leave the outbox. Best effort, like [recordUnlock].
     */
    private fun showRefusedMessages(repository: MessageRepository) {
        appScope.launch {
            try {
                outboxQueue.takeRefusedIds(OutboxKind.MESSAGE).forEach { repository.markFailed(it) }
            } catch (e: Exception) {
                // The next unlock tries again; lock() may have closed the database meanwhile.
            }
        }
    }

    /**
     * Writes this unlock and the wrong codes queued since the last one into the login history,
     * then empties the queue. Best effort: a failure keeps the queue for the next unlock and
     * never stops the dashboard from opening.
     */
    private fun recordUnlock(history: UnlockHistoryRepository) {
        try {
            history.recordUnlock(failedAt = pendingAttempts.read())
            pendingAttempts.clear()
        } catch (e: RuntimeException) {
            // Nothing to log: Logcat must not show unlock activity.
        }
    }

    private companion object {
        /** Encrypted documents live under `filesDir/docs/`. */
        const val DOCS_DIR = "docs"

        /** Decoy-space document files; under the cache directory and deleted on lock. */
        const val DECOY_DOCS_DIR = "decoy_docs"
        const val DEAL_CACHE_PREFS = "public_deal_cache"
    }
}
