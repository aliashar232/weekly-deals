package ca.weeklydeals.app.ui.dashboard

import androidx.annotation.StringRes
import ca.weeklydeals.app.R

/** Applies to newly sent messages only; the receiver keeps their own copy and retention policy. */
enum class ChatExpiryOption(@StringRes val labelRes: Int, val durationMillis: Long?) {
    OFF(R.string.chat_expiry_off, null),
    ONE_HOUR(R.string.chat_expiry_one_hour, 60 * 60_000L),
    ONE_DAY(R.string.chat_expiry_one_day, 24 * 60 * 60_000L),
    SEVEN_DAYS(R.string.chat_expiry_seven_days, 7 * 24 * 60 * 60_000L);

    fun expiresAt(sentAtMillis: Long): Long? = durationMillis?.let { Math.addExact(sentAtMillis, it) }
}
