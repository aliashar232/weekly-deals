package ca.weeklydeals.app.ui.safewalk

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.text.KeyboardOptions
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.ui.theme.DealsDanger
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import java.util.UUID

/**
 * "Walking alone" (story 110). The send path is the one the manual SOS uses after its countdown:
 * the last known location, queued in the SOS outbox under a fresh alert id.
 */
@Composable
fun WalkingAloneRoute(
    getLocationRepository: () -> LocationRepository?,
    getSosQueue: () -> SosQueue?,
    verifyPin: suspend (String) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val repository = getLocationRepository()
    val queue = getSosQueue()
    val key = "walkingAlone:" + listOf(repository, queue).joinToString(":") { System.identityHashCode(it).toString() }
    val viewModel: WalkingAloneViewModel = viewModel(key = key) {
        WalkingAloneViewModel(
            verifyPin = verifyPin,
            send = {
                if (queue == null) {
                    false
                } else {
                    val reading = try {
                        repository?.lastKnown()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    queue.queue(UUID.randomUUID().toString(), reading)
                }
            },
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    WalkingAloneScreen(
        state = state,
        onFingerDown = viewModel::onFingerDown,
        onFingerUp = viewModel::onFingerUp,
        onCancel = viewModel::onCancelRequested,
        onPinSubmitted = viewModel::onPinSubmitted,
        onPinDismissed = viewModel::onPinDismissed,
        onStartAgain = viewModel::onStartAgain,
        onExtend = viewModel::onExtend,
        onLeave = viewModel::onLeave,
        modifier = modifier,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun WalkingAloneScreen(
    state: WalkingAloneUiState,
    onFingerDown: () -> Unit,
    onFingerUp: () -> Unit,
    onCancel: () -> Unit,
    onPinSubmitted: (String) -> Unit,
    onPinDismissed: () -> Unit,
    onStartAgain: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    onExtend: () -> Unit = {},
) {
    val context = LocalContext.current
    // The screen stays on while this is open, so the finger can stay down for the whole walk.
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Back, Quick Exit or any other way out of this screen.
            onLeave()
        }
    }
    val counting = state.hold is HoldState.Countdown
    // While counting, Back does nothing: only the PIN stops the alert.
    BackHandler(enabled = counting) { }

    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            state.hold is HoldState.Fired || state.sent != null -> SentPanel(state.sent, onStartAgain)
            state.hold is HoldState.Countdown -> CountdownPanel(state.hold.endsAtMillis, state.hold.extensionsUsed, onExtend, onCancel)
            else -> HoldPanel(state.hold is HoldState.Holding, onFingerDown, onFingerUp)
        }
    }
    if (state.pinDialog && counting) PinDialog(state, onPinSubmitted, onPinDismissed)
}

@Composable
private fun HoldPanel(holding: Boolean, onDown: () -> Unit, onUp: () -> Unit) {
    Text(
        stringResource(R.string.walk_hold_hint),
        style = MaterialTheme.typography.bodyLarge,
        color = DealsText,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(28.dp))
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 220.dp)
            .testTag("walkHoldButton")
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    onDown()
                    // Up or interrupted: either way the finger is no longer holding.
                    waitForUpOrCancellation()
                    onUp()
                }
            },
        shape = RoundedCornerShape(36.dp),
        color = if (holding) DealsGreen else MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                stringResource(R.string.walk_hold_button),
                style = MaterialTheme.typography.headlineMedium,
                color = if (holding) MaterialTheme.colorScheme.onPrimary else DealsGreen,
                textAlign = TextAlign.Center,
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    Text(
        stringResource(if (holding) R.string.walk_holding_note else R.string.walk_idle_note),
        style = MaterialTheme.typography.bodyMedium,
        color = DealsMuted,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun CountdownPanel(endsAtMillis: Long, extensionsUsed: Int, onExtend: () -> Unit, onCancel: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAtMillis) {
        while (now < endsAtMillis) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(200)
        }
    }
    val seconds = (((endsAtMillis - now).coerceAtLeast(0)) + 999) / 1000
    Text(
        stringResource(R.string.walk_lifted_title),
        style = MaterialTheme.typography.headlineSmall,
        color = DealsDanger,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(R.string.walk_countdown, seconds.toInt()),
        modifier = Modifier.testTag("walkCountdown"),
        style = MaterialTheme.typography.headlineMedium,
        color = DealsText,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(24.dp))
    OutlinedButton(
        onClick = onExtend,
        enabled = extensionsUsed < HoldUntilSafeMachine.MAX_EXTENSIONS,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("walkExtend"),
        shape = RoundedCornerShape(24.dp),
    ) { Text(stringResource(R.string.hardening_walk_extend), style = MaterialTheme.typography.titleLarge) }
    Spacer(Modifier.height(16.dp))
    Button(
        onClick = onCancel,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("walkCancel"),
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
    ) { Text(stringResource(R.string.walk_cancel), style = MaterialTheme.typography.titleLarge) }
}

@Composable
private fun SentPanel(sent: Boolean?, onStartAgain: () -> Unit) {
    Text(
        stringResource(
            when (sent) {
                true -> R.string.walk_sent
                false -> R.string.walk_failed
                null -> R.string.walk_sending
            },
        ),
        modifier = Modifier.testTag("walkSentMessage"),
        style = MaterialTheme.typography.titleLarge,
        color = DealsText,
        textAlign = TextAlign.Center,
    )
    if (sent != null) {
        Spacer(Modifier.height(24.dp))
        OutlinedButton(
            onClick = onStartAgain,
            modifier = Modifier.heightIn(min = 56.dp).testTag("walkStartAgain"),
        ) { Text(stringResource(R.string.walk_again)) }
    }
}

@Composable
private fun PinDialog(state: WalkingAloneUiState, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.walk_pin_title)) },
        text = {
            Column {
                Text(stringResource(R.string.walk_pin_note), color = DealsMuted)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.walk_pin_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.testTag("walkPinField"),
                )
                if (state.pinWrong) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.walk_pin_wrong), color = DealsDanger, modifier = Modifier.testTag("walkPinWrong"))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = pin.length == 6 && !state.pinChecking,
                onClick = { onSubmit(pin); pin = "" },
                modifier = Modifier.testTag("walkPinConfirm"),
            ) { Text(stringResource(R.string.walk_pin_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.walk_pin_back)) } },
    )
}
