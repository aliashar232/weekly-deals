package ca.weeklydeals.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.crypto.AlertCodeSettings
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

/**
 * The real app's Settings tab: Change Privacy PIN (#42.1) and, when [onAlertCode] is given, the
 * emergency alert code (12.1).
 */
@Composable
fun SurvivorSettingsScreen(
    onChangePin: () -> Unit,
    modifier: Modifier = Modifier,
    onAlertCode: (() -> Unit)? = null,
) {
    Column(modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.settings_security_title), style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        Spacer(Modifier.height(8.dp))
        SettingsEntry(
            title = stringResource(R.string.settings_change_pin),
            detail = stringResource(R.string.pin_change_detail),
            tag = "settingsChangePin",
            onClick = onChangePin,
        )
        if (onAlertCode != null) {
            SettingsEntry(
                title = stringResource(R.string.settings_alert_code),
                detail = stringResource(R.string.pin_alert_detail),
                tag = "settingsAlertCode",
                onClick = onAlertCode,
            )
        }
    }
}

@Composable
private fun SettingsEntry(title: String, detail: String, tag: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = DealsText)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = DealsGreen)
    }
    HorizontalDivider(color = DealsBorder)
}

/** Emergency alert code (12.1); [settings] is `AppContainer.alertCodeSettings`. */
@Composable
fun AlertCodeRoute(settings: AlertCodeSettings, modifier: Modifier = Modifier) {
    val viewModel: AlertCodeViewModel = viewModel(key = "alertCode") { AlertCodeViewModel(settings) }
    LaunchedEffect(Unit) { viewModel.refresh() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    AlertCodeScreen(state = state, onSave = viewModel::save, onTurnOff = viewModel::turnOff, modifier = modifier)
}

@Composable
fun AlertCodeScreen(
    state: AlertCodeState,
    onSave: (code: String, confirmedCode: String) -> Unit,
    onTurnOff: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var code by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf("") }
    // Clear the fields once a save or turn-off went through.
    LaunchedEffect(state.message) {
        if (state.message != null) {
            code = ""
            confirmed = ""
        }
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.pin_alert_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsText,
        )
        Text(
            when (state.isSet) {
                true -> stringResource(R.string.pin_alert_status_on)
                false -> stringResource(R.string.pin_alert_status_off)
                null -> stringResource(R.string.pin_alert_status_checking)
            },
            modifier = Modifier.testTag("alertCodeStatus"),
            style = MaterialTheme.typography.titleSmall,
            color = DealsGreen,
        )
        PinField(if (state.isSet == true) stringResource(R.string.pin_alert_new_code) else stringResource(R.string.pin_alert_code), code, { code = it }, "alertCode")
        PinField(stringResource(R.string.pin_alert_confirm), confirmed, { confirmed = it }, "alertCodeConfirm", ImeAction.Done)
        state.error?.let {
            Text(
                it.asString(),
                modifier = Modifier.testTag("alertCodeError"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        state.message?.let {
            Text(
                it.asString(),
                modifier = Modifier.testTag("alertCodeMessage"),
                style = MaterialTheme.typography.bodyMedium,
                color = DealsGreen,
            )
        }
        Button(
            onClick = { onSave(code, confirmed) },
            enabled = !state.busy && state.isSet != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("alertCodeSave"),
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.height(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
            } else {
                Text(if (state.isSet == true) stringResource(R.string.pin_alert_change) else stringResource(R.string.pin_alert_save), fontWeight = FontWeight.SemiBold)
            }
        }
        if (state.isSet == true) {
            OutlinedButton(
                onClick = onTurnOff,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("alertCodeTurnOff"),
            ) {
                Text(stringResource(R.string.pin_alert_turn_off), color = DealsGreen)
            }
        }
    }
}

/**
 * Change Passcode (#42.1); [changePin] is `AppContainer.changePin`. [isAlertCode] refuses a new
 * PIN equal to the emergency alert code (12.1).
 */
@Composable
fun ChangePinRoute(
    changePin: suspend (String, String) -> Boolean,
    modifier: Modifier = Modifier,
    isAlertCode: suspend (String) -> Boolean = { false },
) {
    val viewModel: ChangePinViewModel = viewModel(key = "changePin") { ChangePinViewModel(changePin, isAlertCode) }
    LaunchedEffect(Unit) { viewModel.restart() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ChangePinScreen(state = state, onSubmit = viewModel::submit, modifier = modifier)
}

@Composable
fun ChangePinScreen(
    state: PinFormState,
    onSubmit: (currentPin: String, newPin: String, confirmedPin: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Plain remember: PINs are never saved across process death or configuration restore.
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf("") }
    PinForm(
        intro = stringResource(R.string.pin_change_intro),
        state = state,
        doneMessage = PinMessages.CHANGED,
        submitLabel = stringResource(R.string.pin_change_action),
        onSubmit = { onSubmit(current, new, confirmed) },
        modifier = modifier,
    ) {
        PinField(stringResource(R.string.pin_current), current, { current = it }, "currentPin")
        PinField(stringResource(R.string.pin_new), new, { new = it }, "newPin")
        PinField(stringResource(R.string.pin_new_confirm), confirmed, { confirmed = it }, "confirmPin", ImeAction.Done)
    }
}

/**
 * Forgotten Privacy PIN (#42.2) from the cover's account settings: [verifyPassword] is
 * `AuthManager.verifyPassword` and [resetPin] is `AppContainer.resetForgottenPin`.
 */
@Composable
fun ResetPinRoute(
    verifyPassword: suspend (String) -> AuthResult<String>,
    resetPin: suspend (String, String) -> Boolean,
    modifier: Modifier = Modifier,
    isAlertCode: suspend (String) -> Boolean = { false },
) {
    val viewModel: ResetPinViewModel = viewModel(key = "resetPin") {
        ResetPinViewModel(verifyPassword, resetPin, isAlertCode)
    }
    LaunchedEffect(Unit) { viewModel.restart() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ResetPinScreen(state = state, onSubmit = viewModel::submit, modifier = modifier)
}

/** Ordinary account wording only: nothing says what the PIN protects. */
@Composable
fun ResetPinScreen(
    state: PinFormState,
    onSubmit: (password: String, newPin: String, confirmedPin: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var password by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf("") }
    PinForm(
        intro = stringResource(R.string.pin_reset_intro),
        state = state,
        doneMessage = PinMessages.RESET_DONE,
        submitLabel = stringResource(R.string.pin_reset_action),
        onSubmit = { onSubmit(password, new, confirmed) },
        modifier = modifier,
    ) {
        SecretField(
            label = stringResource(R.string.pin_account_password),
            value = password,
            onValueChange = { password = it },
            tag = "resetPassword",
            keyboardType = KeyboardType.Password,
        )
        PinField(stringResource(R.string.pin_new), new, { new = it }, "newPin")
        PinField(stringResource(R.string.pin_new_confirm), confirmed, { confirmed = it }, "confirmPin", ImeAction.Done)
    }
}

@Composable
private fun PinForm(
    intro: String,
    state: PinFormState,
    doneMessage: UiText,
    submitLabel: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    fields: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.done) {
            Text(
                doneMessage.asString(),
                modifier = Modifier.testTag("pinDone"),
                style = MaterialTheme.typography.bodyLarge,
                color = DealsGreen,
            )
            return@Column
        }
        Text(intro, style = MaterialTheme.typography.bodyMedium, color = DealsText)
        fields()
        state.error?.let {
            Text(
                it.asString(),
                modifier = Modifier.testTag("pinError"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = onSubmit,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pinSubmit"),
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.height(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
            } else {
                Text(submitLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Six digits at most, masked, on a numeric keyboard that does not learn what is typed. */
@Composable
internal fun PinField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    tag: String,
    imeAction: ImeAction = ImeAction.Next,
) {
    SecretField(
        label = label,
        value = value,
        onValueChange = { typed -> onValueChange(typed.filter { it in '0'..'9' }.take(AuthManager.PIN_LENGTH)) },
        tag = tag,
        keyboardType = KeyboardType.NumberPassword,
        imeAction = imeAction,
    )
}

@Composable
private fun SecretField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    tag: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .semantics { contentDescription = label },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        // Password keyboard types also keep the input out of the keyboard's learned words.
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
    )
}

@Preview(showBackground = true, widthDp = 393, heightDp = 600)
@Composable
private fun ChangePinPreview() {
    WeeklyDealsTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            ChangePinScreen(PinFormState(error = PinMessages.MISMATCH), onSubmit = { _, _, _ -> }, Modifier.fillMaxSize())
        }
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 600)
@Composable
private fun ResetPinPreview() {
    WeeklyDealsTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            ResetPinScreen(PinFormState(), onSubmit = { _, _, _ -> }, Modifier.fillMaxSize())
        }
    }
}
