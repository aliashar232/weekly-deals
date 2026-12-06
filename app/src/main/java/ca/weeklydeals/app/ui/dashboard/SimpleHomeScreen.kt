package ca.weeklydeals.app.ui.dashboard
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import kotlinx.coroutines.launch

@Composable
fun SimpleHomeScreen(showWarning: Boolean, dismissWarning: () -> Unit, onHelp: () -> Unit,
                     onLog: () -> Unit, onPlan: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            listOf(Triple(R.string.wwf_get_help, "＋", onHelp), Triple(R.string.wwf_log, "✎", onLog),
                Triple(R.string.wwf_plan, "☷", onPlan), Triple(R.string.wwf_more, "⋯", onMore)).forEach { (label, icon, action) ->
                Button(onClick = action, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 64.dp)) {
                    Text(icon); Spacer(Modifier.width(12.dp)); Text(stringResource(label))
                }
            }
        }
        if (showWarning) item {
            Text(stringResource(R.string.wwf_device_warning))
            TextButton(onClick = dismissWarning) { Text(stringResource(R.string.wwf_continue)) }
        }
    }
}

@Composable
fun GoingDarkScreen(store: PrivateSettingsStore?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progress = store?.state?.collectAsState()?.value?.guideProgress.orEmpty()
    val steps = stringArrayResource(R.array.wwf_going_steps)
    val titles = stringArrayResource(R.array.wwf_going_titles)
    val phases = stringArrayResource(R.array.wwf_going_phases)
    var error by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val index = progress.length.coerceAtMost(steps.size)
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(stringResource(R.string.wwf_going_intro)) }
        if (index < steps.size) item {
            Text(phases[index], style = MaterialTheme.typography.labelLarge)
            Text(titles[index], style = MaterialTheme.typography.titleLarge)
            Text(steps[index])
            val settingsAction = when (index) {
                1, 10 -> Settings.ACTION_SYNC_SETTINGS
                3, 12 -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                13 -> Settings.ACTION_APPLICATION_SETTINGS
                else -> null
            }
            if (settingsAction != null) {
                val intent = Intent(settingsAction)
                if (intent.resolveActivity(context.packageManager) != null)
                    TextButton(onClick = { context.startActivity(intent) }) { Text(stringResource(R.string.wwf_open_setting)) }
            }
        }
        item {
            fun save(value: String) { if (saving || store == null) return
                saving = true
                scope.launch { try { store.setGuideProgress(value); error = false }
                    catch (e: java.io.IOException) { error = true } finally { saving = false } }
            }
            if (index < steps.size) {
                Button(enabled = !saving, onClick = { save(progress + "D") }) { Text(stringResource(R.string.wwf_done)) }
                TextButton(enabled = !saving, onClick = { save(progress + "S") }) { Text(stringResource(R.string.wwf_skip)) }
            } else TextButton(onClick = { save("") }) { Text(stringResource(R.string.wwf_review_again)) }
            if (error) Text(stringResource(R.string.wwf_save_failed))
        }
    }
}
