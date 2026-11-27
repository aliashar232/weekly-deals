package ca.weeklydeals.app.ui.callout

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import ca.weeklydeals.app.R

/**
 * The one-line notice shown before the messages app opens (code words, Call me out): the texts a
 * person sends stay in the phone's Sent messages. Nothing opens until the person taps Continue.
 */
class SentMessageNoticeFlow {
    private var pendingLaunch: (() -> Unit)? = null

    val isShowing: Boolean get() = pendingLaunch != null

    /** The send button was tapped: remember what to open and show the notice. */
    fun request(launch: () -> Unit) { pendingLaunch = launch }

    /** Continue: opens the messages app once, then the notice is gone. */
    fun confirm(): Boolean {
        val launch = pendingLaunch ?: return false
        pendingLaunch = null
        launch()
        return true
    }

    /** Cancel (or tapping outside): nothing opens. */
    fun cancel() { pendingLaunch = null }
}

@Composable
fun SentMessageNoticeDialog(onContinue: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        text = { Text(stringResource(R.string.hardening_sent_notice)) },
        confirmButton = {
            Button(onClick = onContinue, modifier = Modifier.testTag("sentNoticeContinue")) {
                Text(stringResource(R.string.hardening_sent_notice_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.testTag("sentNoticeCancel")) {
                Text(stringResource(R.string.hardening_sent_notice_cancel))
            }
        },
    )
}
