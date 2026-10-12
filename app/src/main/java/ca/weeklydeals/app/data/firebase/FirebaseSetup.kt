package ca.weeklydeals.app.data.firebase

import android.content.Context
import android.util.Log
import ca.weeklydeals.app.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage

class FirebaseClients(
    val auth: FirebaseAuth,
    val functions: FirebaseFunctions,
    val firestore: FirebaseFirestore,
    val storage: FirebaseStorage,
    /** Null against the emulators or without a sender ID: the emulator suite cannot deliver pushes. */
    val messaging: FirebaseMessaging?,
)

/**
 * Starts Firebase from BuildConfig rather than a committed google-services.json
 * (design doc 1.6). Debug builds use the local emulators unless configured otherwise.
 */
object FirebaseSetup {
    /** Must match the region in functions/src/index.ts. */
    const val FUNCTIONS_REGION = "northamerica-northeast1"

    private const val EMULATOR_PROJECT_ID = "demo-deals"
    private const val EMULATOR_API_KEY = "AIzaFakeKeyForTheLocalFirebaseEmulator0"
    private const val AUTH_EMULATOR_PORT = 9099
    private const val FUNCTIONS_EMULATOR_PORT = 5001
    private const val FIRESTORE_EMULATOR_PORT = 8080
    private const val STORAGE_EMULATOR_PORT = 9199
    private const val TAG = "FirebaseSetup"

    // Firestore and Storage reject emulator and cache settings once started, so a second
    // connect() must reuse the first result instead of configuring them again.
    @Volatile
    private var clients: FirebaseClients? = null

    /** Returns null if Firebase is not configured or fails to start; never throws. */
    fun connect(context: Context): FirebaseClients? = try {
        options()?.let { options ->
            clients ?: synchronized(this) { clients ?: connect(context, options).also { clients = it } }
        }
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) Log.w(TAG, "Firebase setup failed: ${e::class.simpleName}")
        null
    }

    private fun connect(context: Context, options: FirebaseOptions): FirebaseClients {
        val app = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app)
        val functions = FirebaseFunctions.getInstance(app, FUNCTIONS_REGION)
        val firestore = FirebaseFirestore.getInstance(app)
        // Memory cache only: offline data belongs in the SQLCipher database, and a disk
        // cache would be plaintext outside it (design doc 3.3.3.e).
        firestore.firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
            .build()
        val storage = FirebaseStorage.getInstance(app)
        if (BuildConfig.FIREBASE_USE_EMULATOR) {
            auth.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, AUTH_EMULATOR_PORT)
            functions.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, FUNCTIONS_EMULATOR_PORT)
            firestore.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, FIRESTORE_EMULATOR_PORT)
            storage.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, STORAGE_EMULATOR_PORT)
        }
        val messaging = if (!BuildConfig.FIREBASE_USE_EMULATOR && options.gcmSenderId != null) {
            // The app above is the default one, which is the only one FCM supports.
            FirebaseMessaging.getInstance()
        } else {
            null
        }
        return FirebaseClients(auth, functions, firestore, storage, messaging)
    }

    private fun options(): FirebaseOptions? {
        if (BuildConfig.FIREBASE_USE_EMULATOR) {
            // Not a real key: the SDKs only check its shape, and the demo- project never
            // reaches real servers.
            return FirebaseOptions.Builder()
                .setProjectId(EMULATOR_PROJECT_ID)
                .setStorageBucket("demo-deals.appspot.com")
                .setApiKey(EMULATOR_API_KEY)
                .setApplicationId("1:000000000000:android:0000000000000000")
                .build()
        }
        val projectId = BuildConfig.FIREBASE_PROJECT_ID
        val apiKey = BuildConfig.FIREBASE_API_KEY
        val appId = BuildConfig.FIREBASE_APP_ID
        if (projectId.isBlank() || apiKey.isBlank() || appId.isBlank()) return null
        return FirebaseOptions.Builder()
            .apply { if (BuildConfig.FIREBASE_STORAGE_BUCKET.isNotBlank()) setStorageBucket(BuildConfig.FIREBASE_STORAGE_BUCKET) }
            .setProjectId(projectId)
            .setApiKey(apiKey)
            .setApplicationId(appId)
            .apply { BuildConfig.FIREBASE_SENDER_ID.takeIf(String::isNotBlank)?.let { setGcmSenderId(it) } }
            .build()
    }
}
