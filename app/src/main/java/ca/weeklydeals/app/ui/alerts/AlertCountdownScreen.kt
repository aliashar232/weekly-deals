package ca.weeklydeals.app.ui.alerts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.sound.SoundAlertState
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import kotlinx.coroutines.delay

/** Display-only countdown; the existing SoundAlertCountdown remains responsible for sending. */
@Composable
fun AlertCountdownScreen(
    state: SoundAlertState,
    onCancel: () -> Unit,
    onReturn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var now by remember(state) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state) {
        while (state is SoundAlertState.Counting) {
            now = System.currentTimeMillis()
            delay(200)
        }
    }
    Column(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            is SoundAlertState.Counting -> {
                Text(stringResource(R.string.alert_countdown_title), style = MaterialTheme.typography.headlineMedium, color = DealsText, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.alert_countdown_body), color = DealsMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(32.dp))
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        val seconds = remainingAlertSeconds(state.endsAtMillis, now)
                        Text(seconds.toString(), fontSize = 72.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.testTag("alertCountdownNumber"))
                        Text(stringResource(R.string.alert_countdown_seconds, seconds), color = DealsText, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
                Spacer(Modifier.height(32.dp))
                Button(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("cancelAlertCountdown"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                ) { Text(stringResource(R.string.alert_countdown_cancel), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            }
            SoundAlertState.Idle, SoundAlertState.CoolingDown -> {
                val idle = state == SoundAlertState.Idle
                Text(stringResource(if (idle) R.string.alert_countdown_idle_title else R.string.alert_countdown_finished_title), color = DealsText, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(stringResource(if (idle) R.string.alert_countdown_idle_body else R.string.alert_countdown_finished_body), color = DealsMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(32.dp))
                Button(onClick = onReturn, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("returnFromAlertCountdown")) { Text(stringResource(R.string.alert_countdown_return)) }
            }
        }
    }
}

/** Round up so the screen does not display zero while cancellation is still available. */
internal fun remainingAlertSeconds(endsAtMillis: Long, nowMillis: Long): Int {
    val remaining = (endsAtMillis - nowMillis).coerceAtLeast(0)
    return (remaining / 1000 + if (remaining % 1000 > 0) 1 else 0).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
