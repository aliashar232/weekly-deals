package ca.weeklydeals.app.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.weeklydeals.app.R

/** Null hides every mic button, so a screen works the same without dictation. */
val LocalDictation = staticCompositionLocalOf<DictationViewModel?> { null }

/** True while [fieldId] is being dictated into: the field is read-only until it ends. */
@Composable
fun isDictating(fieldId: String): Boolean {
    val dictation = LocalDictation.current ?: return false
    val state by dictation.state.collectAsStateWithLifecycle()
    return state.listening && state.fieldId == fieldId
}

/** For a text field's trailingIcon. Null when there is no on-device recognizer, so no space is kept. */
@Composable
fun dictationIcon(
    fieldId: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true,
): (@Composable () -> Unit)? {
    if (LocalDictation.current?.available != true) return null
    return { DictationButton(fieldId, value, onValueChange, enabled) }
}

@Composable
private fun DictationButton(fieldId: String, value: String, onValueChange: (String) -> Unit, enabled: Boolean) {
    val dictation = LocalDictation.current ?: return
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    val listening = isDictating(fieldId)
    val latestValue by rememberUpdatedState(value)
    val write by rememberUpdatedState(onValueChange)
    var explaining by remember { mutableStateOf(false) }
    val askForMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) dictation.start(fieldId, latestValue, language) else dictation.permissionDenied(fieldId)
    }
    LaunchedEffect(dictation, fieldId) {
        dictation.text.collect { if (it.fieldId == fieldId) write(it.value) }
    }
    DisposableEffect(dictation, fieldId) {
        onDispose { dictation.cancelField(fieldId) }
    }
    val pulse by rememberInfiniteTransition(label = "dictationPulse").animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "dictationPulseAlpha",
    )
    val description = stringResource(if (listening) R.string.dictation_stop else R.string.dictation_start)
    IconButton(
        onClick = {
            when {
                listening -> dictation.stop()
                microphoneAllowed(context) -> dictation.start(fieldId, value, language)
                else -> explaining = true
            }
        },
        enabled = enabled,
        modifier = Modifier.testTag("dictate_$fieldId").semantics { contentDescription = description },
    ) {
        DealsIcon(
            symbol = if (listening) DealsSymbol.Stop else DealsSymbol.Mic,
            tint = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp).alpha(if (listening) pulse else 1f),
        )
    }
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text(stringResource(R.string.dictation_permission_title)) },
            text = { Text(stringResource(R.string.dictation_permission_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        explaining = false
                        askForMicrophone.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.testTag("dictationAllow"),
                ) { Text(stringResource(R.string.dictation_permission_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { explaining = false }, modifier = Modifier.testTag("dictationNotNow")) {
                    Text(stringResource(R.string.dictation_permission_not_now))
                }
            },
        )
    }
}

/** The listening line or the reason dictation stopped, shown under [fieldId]'s text field. */
@Composable
fun DictationStatus(fieldId: String, modifier: Modifier = Modifier) {
    val dictation = LocalDictation.current ?: return
    val state by dictation.state.collectAsStateWithLifecycle()
    if (state.fieldId != fieldId) return
    val context = LocalContext.current
    val message = state.message
    Column(modifier.testTag("dictationStatus_$fieldId")) {
        if (state.listening) {
            Text(
                stringResource(R.string.dictation_listening),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        } else if (message != null) {
            Text(
                stringResource(
                    when (message) {
                        DictationMessage.PERMISSION_DENIED -> R.string.dictation_denied
                        DictationMessage.NOTHING_HEARD -> R.string.dictation_nothing_heard
                        DictationMessage.LANGUAGE_UNAVAILABLE -> R.string.dictation_language_unavailable
                        DictationMessage.FAILED -> R.string.dictation_failed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            if (message == DictationMessage.PERMISSION_DENIED) {
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
                        )
                    },
                    modifier = Modifier.testTag("dictationOpenSettings"),
                ) { Text(stringResource(R.string.settings_mic_system_settings)) }
            }
        }
    }
}

private fun microphoneAllowed(context: android.content.Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
