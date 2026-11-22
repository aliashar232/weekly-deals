package ca.weeklydeals.app.ui.entries

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.remote.*

private enum class PracticeStep { Select, Preview, Shared, Removed }

/** Local rehearsal. No repository, cloud account, alert or messaging dependency. */
@Composable
fun SharingPractice(dismiss: () -> Unit, quickExit: () -> Unit) {
    val original = SharedEntry("practice", NoteType.NOTE, stringResource(R.string.share_demo_title), stringResource(R.string.share_demo_body))
    val parts = remember(original) { shareableSentences(original.body) }
    var selected by remember(original) { mutableStateOf(emptySet<Int>()) }
    var step by remember(original) { mutableStateOf(PracticeStep.Select) }
    val preview = remember(original, selected) { original.excerpt(parts, selected) }
    SharingDialog(stringResource(R.string.share_practice), dismiss, quickExit) {
        Text(stringResource(R.string.share_demo_notice), style = MaterialTheme.typography.labelLarge)
        when (step) {
            PracticeStep.Select -> {
                Text(stringResource(R.string.share_demo_pick))
                parts.forEachIndexed { index, text -> ShareChoice(text, index in selected) {
                    selected = if (index in selected) selected - index else selected + index
                } }
                Button(onClick = { step = PracticeStep.Preview }, enabled = preview != null, modifier = Modifier.testTag("practicePreview")) {
                    Text(stringResource(R.string.share_review))
                }
            }
            PracticeStep.Preview -> {
                Text(stringResource(R.string.share_preview, "Sam"))
                preview?.let { EntryPreview(it) }
                Button(onClick = { step = PracticeStep.Shared }) { Text(stringResource(R.string.share_demo_send)) }
                TextButton(onClick = { step = PracticeStep.Select }) { Text(stringResource(R.string.share_back)) }
            }
            PracticeStep.Shared -> {
                Text(stringResource(R.string.share_demo_visible))
                preview?.let { EntryPreview(it) }
                Button(onClick = { step = PracticeStep.Removed }) { Text(stringResource(R.string.share_remove_access)) }
            }
            PracticeStep.Removed -> {
                Text(stringResource(R.string.share_demo_removed), modifier = Modifier.testTag("practiceRemoved"))
                Text(stringResource(R.string.share_demo_original), style = MaterialTheme.typography.titleMedium)
                EntryPreview(original)
                TextButton(onClick = { selected = emptySet(); step = PracticeStep.Select }) { Text(stringResource(R.string.share_practice_again)) }
            }
        }
    }
}
