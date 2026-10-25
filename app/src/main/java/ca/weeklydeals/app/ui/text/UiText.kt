package ca.weeklydeals.app.ui.text

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** Presentation text that resolves in the screen's current language rather than a ViewModel. */
sealed interface UiText {
    data class Resource(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Dynamic(val value: String) : UiText

    @Composable
    fun asString(): String = when (this) {
        is Resource -> stringResource(id, *args.map { if (it is UiText) it.asString() else it }.toTypedArray())
        is Dynamic -> value
    }

    fun asString(context: Context): String = when (this) {
        is Resource -> context.getString(id, *args.map { if (it is UiText) it.asString(context) else it }.toTypedArray())
        is Dynamic -> value
    }
}
