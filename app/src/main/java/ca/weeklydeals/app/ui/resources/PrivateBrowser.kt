package ca.weeklydeals.app.ui.resources

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.staticCompositionLocalOf
import ca.weeklydeals.app.data.cart.CheckoutSession

/**
 * URL allow-list for the hidden app's private in-app browser (#113).
 *
 * Only `https://` URLs with a valid host and no embedded credentials or whitespace are permitted.
 * Plain `http://`, `intent:`, `file:`, `javascript:`, `tel:`, and other schemes are refused so
 * links never downgrade security or escape into external apps.
 */
object PrivateBrowserPolicy {
    private const val HTTPS_PREFIX = "https://"

    fun allows(url: String?): Boolean {
        val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (raw.any(Char::isWhitespace)) return false
        if (!raw.startsWith(HTTPS_PREFIX, ignoreCase = true)) return false
        val authority = raw.substring(HTTPS_PREFIX.length).takeWhile { it != '/' && it != '?' && it != '#' }
        if (authority.isBlank() || '@' in authority) return false
        val host = authority.substringBefore(':')
        return host.isNotBlank() && !host.startsWith('.') && !host.endsWith('.')
    }

    fun normalizeUrl(url: String?): String? {
        val trimmed = url?.trim() ?: return null
        return trimmed.takeIf { allows(it) }
    }
}

/**
 * Tracks whether the hidden app's private browser may hold WebView session data (cookies,
 * WebStorage, saved HTTP auth) and wipes it on close, on background timeout, and on next app
 * start if the process was killed while open (#113).
 *
 * Uses its own SharedPreferences flag separate from the cover checkout browser so the two never
 * interfere, while reusing [CheckoutSession]'s wipe and crash-recovery lifecycle.
 */
class PrivateBrowserSession(
    preferences: SharedPreferences,
    wipe: () -> Unit,
) {
    private val delegate = CheckoutSession(preferences, wipe)

    fun markOpened() = delegate.markOpened()

    /** Wipes cookies, WebStorage, and saved credentials; safe to call when nothing is stored. */
    fun clear() = delegate.clear()

    /** At app start: wipes anything a killed private-browser session left behind. */
    fun clearIfLeftOpen() = delegate.clearIfLeftOpen()

    companion object {
        const val PREFS = "private_browser_session"

        fun forContext(context: Context): PrivateBrowserSession {
            val appContext = context.applicationContext
            val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return PrivateBrowserSession(prefs) {
                CheckoutSession.wipeWebViewData(appContext)
            }
        }
    }
}

/**
 * CompositionLocal provided by the hidden dashboard so any hidden screen (Resources, Safety Plan,
 * Phone safety check, Help answers, Next Chapter) can open an `https://` website inside the
 * private in-app browser instead of Chrome.
 */
val LocalPrivateBrowser = staticCompositionLocalOf<((String) -> Unit)?> { null }
