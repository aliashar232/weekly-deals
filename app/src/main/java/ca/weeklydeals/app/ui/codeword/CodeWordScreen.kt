package ca.weeklydeals.app.ui.codeword

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.callout.SentMessageNoticeDialog
import ca.weeklydeals.app.ui.callout.SentMessageNoticeFlow
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Logic for the code word setup (story 120). The word is kept on the contact, inside the encrypted database. */
object CodeWord {
    const val MIN_LENGTH = 2
    const val MAX_LENGTH = 40

    /** The word tidied up (trimmed, single spaces), or null when it is too short or too long. */
    fun clean(input: String): String? {
        val word = input.trim().replace(Regex("\\s+"), " ")
        return word.takeIf { it.length in MIN_LENGTH..MAX_LENGTH }
    }

    /** Contacts that can be given a code word, most trusted first. */
    fun ranked(contacts: List<ContactEntity>): List<ContactEntity> =
        contacts.sortedWith(compareBy<ContactEntity> { it.priority }.thenBy { it.name.lowercase() })

    /** Fills the explanation template: %1$s is the contact's name, %2$s the code word. */
    fun shareText(template: String, name: String, word: String): String = String.format(template, name, word)
}

@Composable
fun CodeWordRoute(getContactRepository: () -> ContactRepository?, modifier: Modifier = Modifier) {
    val repository = getContactRepository()
    val contacts by (repository?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    CodeWordScreen(
        contacts = contacts,
        failed = failed,
        onSave = { contact, word ->
            val repo = repository ?: return@CodeWordScreen
            scope.launch {
                try {
                    repo.update(contact.copy(codePhrase = word))
                    failed = false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
fun CodeWordScreen(
    contacts: List<ContactEntity>,
    failed: Boolean,
    onSave: (ContactEntity, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val template = stringResource(R.string.codeword_share_text)
    val chooserTitle = stringResource(R.string.codeword_share_title)
    var chosenId by remember { mutableStateOf<String?>(null) }
    val chosen = contacts.firstOrNull { it.id == chosenId }
    val notice = remember { SentMessageNoticeFlow() }
    var showNotice by remember { mutableStateOf(false) }
    if (showNotice) {
        SentMessageNoticeDialog(
            onContinue = { showNotice = false; notice.confirm() },
            onCancel = { showNotice = false; notice.cancel() },
        )
    }
    var input by remember(chosenId) { mutableStateOf(chosen?.codePhrase.orEmpty()) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("codeWord"),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (chosen == null) {
            item { Text(stringResource(R.string.codeword_intro), color = DealsText, style = MaterialTheme.typography.bodyMedium) }
            if (contacts.isEmpty()) {
                item { Text(stringResource(R.string.codeword_no_contacts), color = DealsMuted) }
            }
            items(CodeWord.ranked(contacts), key = { it.id }) { contact ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { chosenId = contact.id }.testTag("codeWordContact"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.heightIn(min = 64.dp).padding(16.dp), verticalArrangement = Arrangement.Center) {
                        Text(contact.name, color = DealsText, style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(if (contact.codePhrase.isNullOrBlank()) R.string.codeword_status_none else R.string.codeword_status_set),
                            color = DealsMuted, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        } else {
            item { Text(stringResource(R.string.codeword_for, chosen.name), style = MaterialTheme.typography.titleMedium, color = DealsText) }
            item { Text(stringResource(R.string.codeword_tip), color = DealsMuted, style = MaterialTheme.typography.bodySmall) }
            item {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(CodeWord.MAX_LENGTH) },
                    label = { Text(stringResource(R.string.codeword_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("codeWordInput"),
                )
            }
            if (failed) item { Text(stringResource(R.string.codeword_save_failed), color = MaterialTheme.colorScheme.error) }
            item {
                Button(
                    onClick = { CodeWord.clean(input)?.let { onSave(chosen, it) } },
                    enabled = CodeWord.clean(input) != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("codeWordSave"),
                ) { Text(stringResource(R.string.codeword_save)) }
            }
            val saved = chosen.codePhrase
            if (!saved.isNullOrBlank()) {
                item {
                    OutlinedButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, CodeWord.shareText(template, chosen.name, saved))
                            notice.request {
                                try {
                                    context.startActivity(Intent.createChooser(send, chooserTitle))
                                } catch (_: ActivityNotFoundException) {
                                    // No app can share text; the person can still tell them in person.
                                }
                            }
                            showNotice = true
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("codeWordShare"),
                    ) { Text(stringResource(R.string.codeword_share)) }
                }
                item {
                    OutlinedButton(
                        onClick = { onSave(chosen, null); input = "" },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("codeWordClear"),
                    ) { Text(stringResource(R.string.codeword_clear)) }
                }
            }
            item {
                OutlinedButton(
                    onClick = { chosenId = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.codeword_choose_other)) }
            }
        }
    }
}
