package ca.weeklydeals.app.ui.resources

import android.content.Intent
import android.net.Uri

object ResourceLinks {
    /** Opens the dialer for review; never places a call or needs CALL_PHONE permission. */
    fun dial(phone: String?): Intent? {
        val raw = phone?.trim() ?: return null
        if (!raw.matches(Regex("[+0-9() .-]+"))) return null
        val number = raw.filter { it.isDigit() || it == '+' }
        if (!number.matches(Regex("[+]?[0-9]+"))) return null
        return Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
    }

    fun website(website: String?): Intent? {
        val raw = website?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = Uri.parse(raw)
        if (uri.scheme !in listOf("https", "http") || uri.host.isNullOrBlank() ||
            uri.userInfo != null || raw.any(Char::isWhitespace)) return null
        return Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    }
}