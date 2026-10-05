package ca.weeklydeals.app.data.firebase

import android.content.Context
import android.util.Log
import ca.weeklydeals.app.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions

class FirebaseClients(val auth: FirebaseAuth, val functions: FirebaseFunctions)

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
    private const val TAG = "FirebaseSetup"

    /** Returns null if Firebase is not configured or fails to start; never throws. */
    fun connect(context: Context): FirebaseClients? = try {
        options()?.let { connect(context, it) }
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) Log.w(TAG, "Firebase setup failed: ${e::class.simpleName}")
        null
    }

    private fun connect(context: Context, options: FirebaseOptions): FirebaseClients {
        val app = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app)
        val functions = FirebaseFunctions.getInstance(app, FUNCTIONS_REGION)
        if (BuildConfig.FIREBASE_USE_EMULATOR) {
            auth.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, AUTH_EMULATOR_PORT)
            functions.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, FUNCTIONS_EMULATOR_PORT)
        }
        return FirebaseClients(auth, functions)
    }

    private fun options(): FirebaseOptions? {
        if (BuildConfig.FIREBASE_USE_EMULATOR) {
            // Not a real key: the SDKs only check its shape, and the demo- project never
            // reaches real servers.
            return FirebaseOptions.Builder()
                .setProjectId(EMULATOR_PROJECT_ID)
                .setApiKey(EMULATOR_API_KEY)
                .setApplicationId("1:000000000000:android:0000000000000000")
                .build()
        }
        val projectId = BuildConfig.FIREBASE_PROJECT_ID
        val apiKey = BuildConfig.FIREBASE_API_KEY
        val appId = BuildConfig.FIREBASE_APP_ID
        if (projectId.isBlank() || apiKey.isBlank() || appId.isBlank()) return null
        return FirebaseOptions.Builder()
            .setProjectId(projectId)
            .setApiKey(apiKey)
            .setApplicationId(appId)
            .build()
    }
}
