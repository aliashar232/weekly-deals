package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R

/**
 * Companion mode (story #103): the locked screen once the survivor has said "I'm safe now".
 * There is no disguise, but the space still needs the Privacy PIN. The PIN goes through the same
 * gate as the cover search ([CompanionPin.toGateInput] adds the `#`), so the alert code and the
 * duress PIN keep working here too. "Bring back the disguise" restores the grocery cover at once.
 */
@Composable
fun CompanionCoverScreen(
    pin: String,
    showError: Boolean,
    onPinChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRestoreDisguise: () -> Unit,
    onCallEmergency: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.companion_locked_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.companion_locked_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        OutlinedTextField(
            value = pin,
            onValueChange = { onPinChange(CompanionPin.clean(it)) },
            singleLine = true,
            label = { Text(stringResource(R.string.companion_pin_label)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (CompanionPin.isComplete(pin)) onSubmit() }),
            isError = showError,
            supportingText = if (showError) ({ Text(stringResource(R.string.companion_pin_error)) }) else null,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().testTag("companionPin"),
        )
        Button(
            onClick = onSubmit,
            enabled = CompanionPin.isComplete(pin),
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp)
                .testTag("companionOpen"),
        ) { Text(stringResource(R.string.companion_open)) }
        Spacer(Modifier.height(32.dp))
        OutlinedButton(
            onClick = onRestoreDisguise,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 52.dp).testTag("companionRestore"),
        ) { Text(stringResource(R.string.companion_restore_disguise)) }
        TextButton(onClick = onCallEmergency, modifier = Modifier.padding(top = 8.dp).testTag("companionEmergency")) {
            Text(stringResource(R.string.companion_call_911))
        }
    }
}

/** Pure helpers for the companion PIN field, kept out of Compose so they are unit tested. */
object CompanionPin {
    const val LENGTH = 6
    fun clean(raw: String): String = raw.filter(Char::isDigit).take(LENGTH)
    fun isComplete(pin: String): Boolean = pin.length == LENGTH && pin.all(Char::isDigit)
    /** The cover gate expects `#` and six digits. */
    fun toGateInput(pin: String): String = "#$pin"
}
