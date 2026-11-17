package ca.weeklydeals.app.ui.fakecall

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.fakecall.FakeCallDelay
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

private enum class CallerPreset(val labelRes: Int) {
    MOM(R.string.fake_call_preset_mom),
    WORK(R.string.fake_call_preset_work),
    SAM(R.string.fake_call_preset_sam),
}

private val delayLabels = listOf(
    FakeCallDelay.NOW to R.string.fake_call_when_now,
    FakeCallDelay.IN_ONE_MINUTE to R.string.fake_call_when_1_min,
    FakeCallDelay.IN_FIVE_MINUTES to R.string.fake_call_when_5_min,
)

/** Hidden-app screen that schedules the fake incoming call (63.1). */
@Composable
fun FakeCallRoute(viewModel: FakeCallViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The switches live in system settings, so look again whenever the user comes back.
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // Clears the "scheduled for" line once the call has rung.
    LaunchedEffect(state.scheduledAtMillis) {
        while (state.scheduledAtMillis != null) {
            delay(1_000L)
            viewModel.refresh()
        }
    }
    FakeCallScreen(
        state = state,
        onBack = onBack,
        onSchedule = viewModel::schedule,
        onCancel = viewModel::cancel,
        onOpenExactAlarmSettings = {
            context.startSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
        },
        onOpenFullScreenSettings = {
            if (Build.VERSION.SDK_INT >= 34) {
                context.startSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
            }
        },
        onOpenNotificationSettings = {
            context.startSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        },
        modifier = modifier,
    )
}

/** True when the phone lets this app show full-screen calls (always before Android 14). */
fun Context.canUseFullScreenCalls(): Boolean =
    Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() != false

private fun Context.startSettings(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        // Some phones have no such page; the warning above stays and nothing else breaks.
    }
}

@Composable
fun FakeCallScreen(
    state: FakeCallUiState,
    onBack: () -> Unit,
    onSchedule: (callerName: String, delay: FakeCallDelay) -> Unit,
    onCancel: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenFullScreenSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    // Kept in memory only: the caller name is never saved.
    var preset by remember { mutableStateOf<CallerPreset?>(CallerPreset.MOM) }
    var customName by remember { mutableStateOf("") }
    var delay by remember { mutableStateOf(FakeCallDelay.IN_ONE_MINUTE) }
    val presetName = preset?.let { stringResource(it.labelRes) }
    val callerName = presetName ?: customName.trim()

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextButton(onClick = onBack, modifier = Modifier.testTag("fakeCallBack")) {
            Text(stringResource(R.string.hidden_root_your_space_63050c))
        }
        Text(stringResource(R.string.fake_call_intro), color = DealsText)

        Text(stringResource(R.string.fake_call_caller_title), style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CallerPreset.entries.forEach { entry ->
                FilterChip(
                    selected = preset == entry,
                    onClick = { preset = entry },
                    label = { Text(stringResource(entry.labelRes)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("fakeCallPreset-${entry.name}"),
                )
            }
            FilterChip(
                selected = preset == null,
                onClick = { preset = null },
                label = { Text(stringResource(R.string.fake_call_preset_custom)) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("fakeCallPreset-CUSTOM"),
            )
        }
        if (preset == null) {
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it.take(MAX_NAME_LENGTH) },
                label = { Text(stringResource(R.string.fake_call_custom_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("fakeCallCustomName"),
            )
        }

        Text(stringResource(R.string.fake_call_when_title), style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            delayLabels.forEach { (option, label) ->
                FilterChip(
                    selected = delay == option,
                    onClick = { delay = option },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("fakeCallWhen-${option.name}"),
                )
            }
        }

        Button(
            onClick = { onSchedule(callerName, delay) },
            enabled = callerName.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("fakeCallSchedule"),
        ) { Text(stringResource(R.string.fake_call_schedule)) }

        val scheduledAt = state.scheduledAtMillis
        if (scheduledAt != null) {
            Text(
                stringResource(R.string.fake_call_scheduled_for, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(scheduledAt))),
                color = DealsGreen,
                modifier = Modifier.testTag("fakeCallScheduled"),
            )
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("fakeCallCancel"),
            ) { Text(stringResource(R.string.fake_call_cancel)) }
        }

        if (!state.canScheduleExact) {
            Notice(R.string.fake_call_inexact_notice, R.string.fake_call_open_alarms_settings, onOpenExactAlarmSettings, "fakeCallExactNotice")
        }
        if (!state.canUseFullScreenIntent) {
            Notice(R.string.fake_call_fullscreen_notice, R.string.fake_call_open_fullscreen_settings, onOpenFullScreenSettings, "fakeCallFullScreenNotice")
        }
        if (!state.notificationsEnabled) {
            Notice(R.string.fake_call_notifications_notice, R.string.fake_call_open_notification_settings, onOpenNotificationSettings, "fakeCallNotificationsNotice")
        }
    }
}

@Composable
private fun Notice(message: Int, button: Int, onClick: () -> Unit, tag: String) {
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(message), color = DealsMuted, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(button))
        }
    }
}

private const val MAX_NAME_LENGTH = 40
