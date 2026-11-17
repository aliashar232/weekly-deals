package ca.weeklydeals.app.data.cart

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import androidx.core.content.edit

/**
 * Keeps the private checkout browser from leaving an Amazon session behind (backlog #55,
 * design doc 3.2.11 as proposed). The session is wiped when checkout closes, after two minutes
 * in the background, and on the next app start if the app was killed with checkout open.
 *
 * A flag records that checkout may hold a session, so an ordinary start never loads WebView.
 */
class CheckoutSession(
    private val preferences: SharedPreferences,
    /** Deletes cookies, web storage and saved logins; must run on the main thread. */
    private val wipe: () -> Unit,
) {
    fun markOpened() {
        preferences.edit(commit = true) { putBoolean(OPEN_KEY, true) }
    }

    /** Wipes the session; safe to call when nothing is stored. Main thread. */
    fun clear() {
        try {
            wipe()
        } finally {
            preferences.edit(commit = true) { putBoolean(OPEN_KEY, false) }
        }
    }

    /** At app start: wipes what a killed checkout left behind. Main thread. */
    fun clearIfLeftOpen() {
        if (preferences.getBoolean(OPEN_KEY, false)) clear()
    }

    companion object {
        private const val OPEN_KEY = "checkout_may_hold_session"
        const val PREFS = "cover_checkout"

        /** Deletes everything WebView keeps outside a WebView instance (cache is cleared by the screen). */
        fun wipeWebViewData(context: Context) {
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                removeSessionCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
        }
    }
}
