package ca.weeklydeals.app.ui.checkin

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.checkin.CheckInCoordinator
import ca.weeklydeals.app.data.checkin.CheckInPhase
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CheckInRoute(coordinator: CheckInCoordinator, onOpenLocation: () -> Unit, modifier: Modifier = Modifier, showTitle: Boolean = true) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val plan by coordinator.state.collectAsStateWithLifecycle()
    var minutes by remember { mutableStateOf("15") }
    var note by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastBatteryCheck by remember { mutableLongStateOf(0L) }
    fun canAlarm() = context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    fun canNotify(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(ca.weeklydeals.app.data.checkin.CheckInNotifier.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }
    var alarms by remember { mutableStateOf(canAlarm()) }
    var notifications by remember { mutableStateOf(canNotify()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = canNotify() }
    fun refresh() {
        alarms = canAlarm(); notifications = canNotify()
        scope.launch {
            try { coordinator.recover(); loaded = true; error = null }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = R.string.checkin_load_failed }
        }
    }
    DisposableEffect(coordinator, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(coordinator) { refresh() }
    LaunchedEffect(plan?.id, plan?.phase) {
        while (true) {
            now = System.currentTimeMillis()
            val current = plan
            if (current?.phase == CheckInPhase.ACTIVE && now >= current.dueAt) {
                try { if (!coordinator.tick(current.id)) error = R.string.checkin_queue_retry }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = R.string.checkin_queue_retry }
            }
            if (current?.phase == CheckInPhase.ACTIVE && now - lastBatteryCheck >= 60_000) {
                lastBatteryCheck = now
                ca.weeklydeals.app.data.checkin.BatteryLevel.read(context)?.let {
                    runCatching { coordinator.onBattery(it.percent, it.charging) }
                }
            }
            delay(1000)
        }
    }
    fun action(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = R.string.checkin_action_failed }
            finally { busy = false }
        }
    }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Column(modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (showTitle) Text(stringResource(R.string.checkin_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.checkin_intro), color = DealsMuted)
        if (!loaded && error == null) CircularProgressIndicator()
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("checkInError")) }
        if (!loaded && error != null) OutlinedButton(onClick = ::refresh) { Text(stringResource(R.string.checkin_retry)) }
        if (!alarms) {
            Text(stringResource(R.string.checkin_alarm_notice), color = DealsMuted)
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                    .onFailure { error = R.string.checkin_settings_failed }
            }, modifier = Modifier.testTag("checkInAlarmPermission")) { Text(stringResource(R.string.checkin_alarm_allow)) }
        }
        if (!notifications) {
            Text(stringResource(R.string.checkin_notifications_notice), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                    .onFailure { error = R.string.checkin_settings_failed }
            }) { Text(stringResource(R.string.checkin_notifications_allow)) }
        }
        val current = plan
        if (loaded && current?.phase == CheckInPhase.ACTIVE) {
            Text(stringResource(R.string.checkin_active), style = MaterialTheme.typography.titleLarge, color = DealsGreen, modifier = Modifier.testTag("checkInActive"))
            Text(stringResource(R.string.checkin_due, format.format(Date(current.dueAt))))
            val seconds = ((current.dueAt - now).coerceAtLeast(0) + 999) / 1000
            Text("${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}", style = MaterialTheme.typography.displaySmall, modifier = Modifier.testTag("checkInCountdown"))
            if (current.destination.isNotEmpty()) Text(stringResource(R.string.checkin_going_to, current.destination), Modifier.testTag("checkInDestination"))
            if (current.note.isNotEmpty()) Text(current.note, Modifier.testTag("checkInPrivateNote"))
            Text(stringResource(R.string.checkin_battery_note), color = DealsMuted, style = MaterialTheme.typography.bodySmall)
            Text(current.location?.let { stringResource(R.string.checkin_location_time, format.format(Date(it.recordedAt))) }
                ?: stringResource(R.string.checkin_no_location), color = DealsMuted)
            Button(onClick = { action { if (!coordinator.checkIn()) error = R.string.checkin_too_late } }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("checkInNow")) { Text(stringResource(R.string.checkin_now)) }
            OutlinedButton(onClick = { action { if (!coordinator.cancel()) error = R.string.checkin_too_late } }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("checkInCancel")) { Text(stringResource(R.string.checkin_cancel)) }
        } else if (loaded) {
            current?.let {
                Text(stringResource(when (it.phase) {
                    CheckInPhase.CHECKED_IN -> R.string.checkin_complete
                    CheckInPhase.CANCELLED -> R.string.checkin_cancelled
                    CheckInPhase.SOS_QUEUED -> R.string.checkin_queued
                    else -> R.string.checkin_active
                }), modifier = Modifier.testTag("checkInResult"), color = DealsGreen)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 15, 30, 60).forEach { value ->
                    FilterChip(selected = minutes == value.toString(), onClick = { minutes = value.toString() },
                        label = { Text(stringResource(R.string.checkin_minutes_short, value)) }, modifier = Modifier.testTag("checkInPreset$value"))
                }
            }
            OutlinedTextField(minutes, { minutes = it.filter { char -> char in '0'..'9' }.take(4) },
                label = { Text(stringResource(R.string.checkin_duration)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !busy,
                supportingText = { Text(stringResource(R.string.checkin_duration_hint)) }, modifier = Modifier.fillMaxWidth().testTag("checkInMinutes"))
            OutlinedTextField(destination, { destination = it.take(CheckInCoordinator.MAX_DESTINATION) },
                label = { Text(stringResource(R.string.checkin_destination)) }, enabled = !busy, singleLine = true,
                supportingText = { Text(stringResource(R.string.checkin_destination_hint)) }, modifier = Modifier.fillMaxWidth().testTag("checkInDestinationInput"))
            OutlinedTextField(note, { note = it.take(CheckInCoordinator.MAX_NOTE) },
                label = { Text(stringResource(R.string.checkin_note)) }, enabled = !busy, minLines = 2,
                supportingText = { Text(stringResource(R.string.checkin_note_hint)) }, modifier = Modifier.fillMaxWidth().testTag("checkInNote"))
            Button(onClick = { action { coordinator.start(minutes.toInt(), note, destination); note = ""; destination = "" } },
                enabled = alarms && !busy && minutes.toIntOrNull()?.let { it in 1..1440 } == true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("checkInStart")) { Text(stringResource(R.string.checkin_start)) }
        }
        OutlinedButton(onClick = onOpenLocation, modifier = Modifier.fillMaxWidth().testTag("checkInLocation")) { Text(stringResource(R.string.checkin_location_alerts)) }
        Text(stringResource(R.string.checkin_limits), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        if (busy) CircularProgressIndicator(Modifier.testTag("checkInBusy"))
    }
}
