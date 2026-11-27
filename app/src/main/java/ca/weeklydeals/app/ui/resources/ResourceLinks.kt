package ca.weeklydeals.app.ui.resources

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import ca.weeklydeals.app.R

enum class ExternalLinkKind { CALL, WEBSITE }

data class PendingExternalLink(
    val kind: ExternalLinkKind,
    val intent: Intent,
    val copyableValue: String,
)

/**
 * One-time notice gate for external calls and website links (COMMON rule 11).
 * The first tap returns a [PendingExternalLink] so the UI can show the call-log/browser-history
 * warning with "Copy number" and "Continue". Once acknowledged, subsequent taps launch immediately.
 */
class ExternalLinkNoticeGate(
    private val isAcknowledged: () -> Boolean,
    private val markAcknowledged: () -> Unit,
) {
    fun request(
        kind: ExternalLinkKind,
        intent: Intent,
        copyableValue: String,
        onOpen: (Intent) -> Unit,
    ): PendingExternalLink? {
        if (isAcknowledged()) {
            onOpen(intent)
            return null
        }
        return PendingExternalLink(kind, intent, copyableValue)
    }

    fun confirmAndOpen(pending: PendingExternalLink, onOpen: (Intent) -> Unit) {
        markAcknowledged()
        onOpen(pending.intent)
    }

    companion object {
        fun forContext(context: Context): ExternalLinkNoticeGate {
            val prefs = context.applicationContext.getSharedPreferences(
                ResourceLinks.NOTICE_PREFS,
                Context.MODE_PRIVATE,
            )
            return ExternalLinkNoticeGate(
                isAcknowledged = { prefs.getBoolean(ResourceLinks.KEY_NOTICE_ACK, false) },
                markAcknowledged = { prefs.edit().putBoolean(ResourceLinks.KEY_NOTICE_ACK, true).apply() },
            )
        }
    }
}

object ResourceLinks {
    internal const val NOTICE_PREFS = "resource_links_notice"
    internal const val KEY_NOTICE_ACK = "external_link_notice_acknowledged"

    /** Opens the dialer for review; never places a call or needs CALL_PHONE permission. */
    fun dial(phone: String?): Intent? {
        val raw = phone?.trim() ?: return null
        if (!raw.matches(Regex("[+0-9() .-]+"))) return null
        val number = raw.filter { it.isDigit() || it == '+' }
        if (!number.matches(Regex("[+]?[0-9]+"))) return null
        return Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
    }

    /** Returns a normalized `https://` URL for the private in-app browser, or null if unsafe. */
    fun privateWebsiteUrl(website: String?): String? = PrivateBrowserPolicy.normalizeUrl(website)

    fun website(website: String?): Intent? {
        val safeUrl = PrivateBrowserPolicy.normalizeUrl(website) ?: return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).addCategory(Intent.CATEGORY_BROWSABLE)
    }

    /** Copies a phone number or link to the system clipboard (cleared when the app locks). */
    fun copyToClipboard(context: Context, value: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText("", value))
        return true
    }
}

@Composable
fun ExternalLinkNoticeDialog(
    pending: PendingExternalLink,
    onCopy: () -> Unit,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.resources_link_notice_title)) },
        text = { Text(stringResource(R.string.resources_link_notice_body)) },
        confirmButton = {
            Button(
                onClick = onContinue,
                modifier = Modifier.testTag("externalLinkNoticeContinue"),
            ) {
                Text(stringResource(R.string.resources_link_notice_continue))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCopy,
                modifier = Modifier.testTag("externalLinkNoticeCopy"),
            ) {
                Text(
                    if (pending.kind == ExternalLinkKind.CALL) {
                        stringResource(R.string.resources_link_notice_copy_number)
                    } else {
                        stringResource(R.string.resources_link_notice_copy_link)
                    },
                )
            }
        },
    )
}
