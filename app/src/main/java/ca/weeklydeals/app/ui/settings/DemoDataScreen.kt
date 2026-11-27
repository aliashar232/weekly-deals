package ca.weeklydeals.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.core.DemoPersona
import ca.weeklydeals.app.core.DemoSeeder
import kotlinx.coroutines.launch

/** Debug builds only (story #104): fill the space with one of three fictional stories, or clear it. */
@Composable
fun DemoDataScreen(seeder: DemoSeeder, onApplied: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<Int?>(null) }
    fun run(label: Int, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            val ok = runCatching { block() }.isSuccess
            busy = false
            done = if (ok) label else R.string.demo_failed
            onApplied()
        }
    }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.demo_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.demo_body), style = MaterialTheme.typography.bodySmall)
        listOf(
            Triple(DemoPersona.CRISIS, R.string.demo_crisis, R.string.demo_crisis_detail),
            Triple(DemoPersona.PREPARING, R.string.demo_preparing, R.string.demo_preparing_detail),
            Triple(DemoPersona.AFTER, R.string.demo_after, R.string.demo_after_detail),
        ).forEach { (persona, title, detail) ->
            Button(
                onClick = { run(title) { seeder.apply(persona) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("demo_${persona.name}"),
            ) { Text(stringResource(title)) }
            Text(stringResource(detail), style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(
            onClick = { run(R.string.demo_reset) { seeder.reset() } },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("demoReset"),
        ) { Text(stringResource(R.string.demo_reset)) }
        done?.let { Text(stringResource(R.string.demo_done, stringResource(it)), style = MaterialTheme.typography.bodyMedium) }
    }
}
