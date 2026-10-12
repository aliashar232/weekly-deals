package ca.weeklydeals.app.data.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Decides whether to offer deal notifications (design doc 3.2.9): only on Android 13+, only
 * while the permission is missing, and only once per install, so a refusal is respected and
 * the cover app keeps working without it. The stored flag says nothing beyond "asked".
 */
class NotificationOffer(private val context: Context) {

    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun shouldOffer(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !preferences.getBoolean(ASKED, false)

    // core-ktx's edit {} is only a transitive dependency here, so use the platform API.
    @SuppressLint("UseKtx")
    fun markOffered() {
        preferences.edit().putBoolean(ASKED, true).apply()
    }

    companion object {
        // Only requested after shouldOffer() has checked for Android 13+.
        @SuppressLint("InlinedApi")
        const val PERMISSION = Manifest.permission.POST_NOTIFICATIONS
        private const val PREFERENCES = "deal_alerts"
        private const val ASKED = "offered"
    }
}
