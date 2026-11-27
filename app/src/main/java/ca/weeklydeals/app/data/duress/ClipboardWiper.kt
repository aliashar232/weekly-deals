package ca.weeklydeals.app.data.duress

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build

/**
 * Empties the system clipboard when the hidden app locks, so a number or text the survivor copied
 * (for example "Copy number" before a call) is not left for the next person holding the phone.
 *
 * Best effort and silent: the clipboard may be unavailable (a background process on newer Android
 * restricts it), and a failure here must never stop the app from locking or log anything.
 */
class ClipboardWiper(private val manager: ClipboardManager?) {
    constructor(context: Context) : this(context.getSystemService(ClipboardManager::class.java))

    fun wipe() {
        val clipboard = manager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboard.clearPrimaryClip()
            } else {
                clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        } catch (e: RuntimeException) {
            // Nothing to log: the hidden app must leave no traces in Logcat.
        }
    }
}
