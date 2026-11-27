package ca.weeklydeals.app.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.LocaleList
import android.provider.Settings
import android.view.ContextThemeWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.text.layoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.local.entity.UnlockAttemptEntity
import ca.weeklydeals.app.data.repository.UnlockHistoryRepository
import ca.weeklydeals.app.data.satellite.CompactSos
import ca.weeklydeals.app.data.settings.HiddenAppLanguage
import ca.weeklydeals.app.data.settings.HiddenAppTheme
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.data.sound.ListeningStatus
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Apply only around the unlocked subtree. This never changes the application or activity locale. */
@Composable
fun HiddenAppLocale(language: HiddenAppLanguage, content: @Composable () -> Unit) {
    val original = LocalContext.current
    val configuration = LocalConfiguration.current
    val locale = remember(language, configuration) {
        if (language == HiddenAppLanguage.DEVICE) configuration.locales[0] else Locale.forLanguageTag(language.languageTag)
    }
    val hiddenConfiguration = remember(configuration, language) {
        hiddenAppConfiguration(configuration, language)
    }
    // Keep the Activity in the context chain: permission helpers, external links and Compose
    // components still need it. A bare createConfigurationContext would lose that chain.
    val hiddenContext = remember(original, hiddenConfiguration, language) {
        if (language == HiddenAppLanguage.DEVICE) original else
            ContextThemeWrapper(original, 0).apply { applyOverrideConfiguration(hiddenConfiguration) }
    }
    CompositionLocalProvider(
        LocalContext provides hiddenContext,
        LocalConfiguration provides hiddenConfiguration,
        LocalLayoutDirection provides if (locale.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) {
            LayoutDirection.Rtl
        } else {
            LayoutDirection.Ltr
        },
        content = content,
    )
}

/** Copies the device configuration so selecting a private language cannot mutate the cover. */
internal fun hiddenAppConfiguration(deviceConfiguration: Configuration, language: HiddenAppLanguage): Configuration =
    Configuration(deviceConfiguration).apply {
        if (language != HiddenAppLanguage.DEVICE) {
            val locale = Locale.forLanguageTag(language.languageTag)
            setLocales(LocaleList(locale))
            setLayoutDirection(locale)
        }
    }

/** The settings tab callback surface. Its parent owns navigation and the vault lifecycle. */
@Composable
fun SprintSettingsScreen(
    onChangePin: () -> Unit,
    onAlertCode: () -> Unit,
    onSosMessage: () -> Unit,
    onLoginHistory: () -> Unit,
    onLanguage: () -> Unit,
    onTheme: () -> Unit,
    onTriggerPhrase: () -> Unit,
    onMicrophone: () -> Unit,
    onEraseData: () -> Unit,
    modifier: Modifier = Modifier,
    onExportEvidence: () -> Unit = {},
    onDisguise: () -> Unit = {},
    onDuress: () -> Unit = {},
    onCoDesign: () -> Unit = {},
) {
    SettingsColumn(modifier) {
        Text(stringResource(R.string.settings_security_title), style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        SprintSettingsEntry(R.string.settings_change_pin, R.string.settings_change_pin_detail, "settingsChangePin", onChangePin)
        SprintSettingsEntry(R.string.settings_alert_code, R.string.settings_alert_code_detail, "settingsAlertCode", onAlertCode)
        SprintSettingsEntry(R.string.duress_settings_title, R.string.duress_settings_detail, "settingsDuress", onDuress)
        SprintSettingsEntry(R.string.settings_sos_message, R.string.settings_sos_message_detail, "settingsSosMessage", onSosMessage)
        SprintSettingsEntry(R.string.settings_history, R.string.settings_history_detail, "settingsLoginHistory", onLoginHistory)
        SprintSettingsEntry(R.string.settings_language, R.string.settings_language_detail, "settingsLanguage", onLanguage)
        SprintSettingsEntry(R.string.settings_theme, R.string.settings_theme_detail, "settingsTheme", onTheme)
        SprintSettingsEntry(R.string.settings_trigger, R.string.settings_trigger_detail, "settingsTriggerPhrase", onTriggerPhrase)
        SprintSettingsEntry(R.string.settings_microphone, R.string.settings_microphone_detail, "settingsMicrophone", onMicrophone)
        SprintSettingsEntry(R.string.evidence_title, R.string.evidence_settings_detail, "settingsEvidenceExport", onExportEvidence)
        SprintSettingsEntry(R.string.settings_disguise, R.string.settings_disguise_detail, "settingsDisguise", onDisguise)
        SprintSettingsEntry(R.string.codesign_settings_title, R.string.codesign_settings_detail, "settingsCoDesign", onCoDesign)
        SprintSettingsEntry(R.string.settings_erase, R.string.settings_erase_detail, "settingsEraseData", onEraseData)
    }
}

@Composable
private fun SprintSettingsEntry(title: Int, detail: Int, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, color = DealsText)
            Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        }
        Text("›", color = DealsGreen, style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider(color = DealsBorder)
}

/** [onErased] is called for full success and partial failure: both must close the private app. */
@Composable
fun EraseDataRoute(
    verifyPin: suspend (String) -> Boolean,
    eraseData: suspend () -> Boolean,
    onErased: (allStepsSucceeded: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: EraseDataViewModel = viewModel(key = "eraseData") { EraseDataViewModel(verifyPin, eraseData) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) {
        vm.restart()
        vm.state.collect { it.erased?.let(onErased) }
    }
    EraseDataScreen(state, vm::submit, modifier)
}

@Composable
fun EraseDataScreen(state: EraseDataState, onSubmit: (String, Boolean) -> Unit, modifier: Modifier = Modifier) {
    // No rememberSaveable: the PIN must never reach saved state or process-restoration bundles.
    var pin by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    LaunchedEffect(state.erased) { if (state.erased != null) pin = "" }
    SettingsColumn(modifier) {
        Text(stringResource(R.string.settings_erase_intro), color = DealsText)
        Text(stringResource(R.string.settings_erase_cloud_notice), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        Row(Modifier.fillMaxWidth().clickable(enabled = !state.busy, role = Role.Checkbox) { confirmed = !confirmed }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = confirmed, onCheckedChange = { confirmed = it }, enabled = !state.busy, modifier = Modifier.testTag("eraseConfirm"))
            Text(stringResource(R.string.settings_erase_confirm), Modifier.weight(1f))
        }
        OutlinedTextField(
            value = pin,
            onValueChange = { pin = it.filter { char -> char in '0'..'9' }.take(6) },
            label = { Text(stringResource(R.string.settings_erase_pin)) },
            singleLine = true,
            enabled = !state.busy,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().testTag("erasePin"),
        )
        state.error?.let {
            ErrorText(when (it) {
                EraseDataError.PIN_FORMAT -> R.string.settings_pin_format
                EraseDataError.WRONG_PIN -> R.string.settings_pin_wrong
                EraseDataError.VERIFY_FAILED -> R.string.settings_pin_failed
            })
        }
        Button(
            onClick = { onSubmit(pin, confirmed) },
            enabled = confirmed && !state.busy && state.erased == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("eraseSubmit"),
        ) { Text(stringResource(R.string.settings_erase_action)) }
        if (state.busy) CircularProgressIndicator()
    }
}

@Composable
fun LoginHistoryRoute(repository: UnlockHistoryRepository, modifier: Modifier = Modifier) {
    var entries by remember(repository) { mutableStateOf<List<UnlockAttemptEntity>?>(null) }
    var failed by remember(repository) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(repository, retry) {
        failed = false
        try {
            repository.observeRecent().collect { entries = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    SettingsColumn(modifier) {
        Text(stringResource(R.string.settings_history_intro), color = DealsMuted)
        when {
            failed -> { ErrorText(R.string.settings_load_error); OutlinedButton(onClick = { retry++ }) { Text(stringResource(R.string.settings_retry)) } }
            entries == null -> CircularProgressIndicator()
            entries!!.isEmpty() -> Text(stringResource(R.string.settings_history_empty), Modifier.testTag("loginHistoryEmpty"))
            else -> {
                val locale = LocalConfiguration.current.locales[0]
                val format = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale) }
                entries!!.forEach { attempt ->
                    Column(Modifier.fillMaxWidth().testTag("loginHistoryEntry")) {
                        Text(stringResource(if (attempt.success) R.string.settings_history_unlock else R.string.settings_history_failure), color = if (attempt.success) DealsGreen else MaterialTheme.colorScheme.error)
                        Text(format.format(Date(attempt.at)), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
                    }
                    HorizontalDivider(color = DealsBorder)
                }
            }
        }
    }
}

@Composable
fun HiddenLanguageRoute(settings: PrivateSettingsStore, modifier: Modifier = Modifier) {
    val state by settings.state.collectAsStateWithLifecycle()
    SettingsChoiceRoute(
        settings = settings,
        intro = R.string.settings_language_intro,
        choices = HiddenAppLanguage.entries,
        selected = state.language,
        tag = { "language${it.name}" },
        label = {
            when (it) {
                HiddenAppLanguage.DEVICE -> R.string.settings_language_device
                HiddenAppLanguage.ENGLISH -> R.string.settings_language_english
                HiddenAppLanguage.SPANISH -> R.string.settings_language_spanish
            }
        },
        save = settings::setLanguage,
        modifier = modifier,
    )
}

@Composable
fun HiddenThemeRoute(settings: PrivateSettingsStore, modifier: Modifier = Modifier) {
    val state by settings.state.collectAsStateWithLifecycle()
    SettingsChoiceRoute(
        settings = settings,
        intro = R.string.settings_theme_intro,
        choices = HiddenAppTheme.entries,
        selected = state.theme,
        tag = { "theme${it.name}" },
        label = {
            when (it) {
                HiddenAppTheme.SYSTEM -> R.string.settings_theme_system
                HiddenAppTheme.LIGHT -> R.string.settings_theme_light
                HiddenAppTheme.DARK -> R.string.settings_theme_dark
            }
        },
        save = settings::setTheme,
        modifier = modifier,
    )
}

@Composable
private fun <T> SettingsChoiceRoute(
    settings: PrivateSettingsStore,
    intro: Int,
    choices: List<T>,
    selected: T,
    tag: (T) -> String,
    label: (T) -> Int,
    save: suspend (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var ready by remember(settings) { mutableStateOf(false) }
    var failed by remember(settings) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(settings, retry) {
        failed = false
        try { settings.load(); ready = true } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    SettingsColumn(modifier) {
        Text(stringResource(intro), color = DealsMuted)
        if (failed && !ready) {
            ErrorText(R.string.settings_load_error)
            OutlinedButton(onClick = { retry++ }) { Text(stringResource(R.string.settings_retry)) }
        } else if (!ready) CircularProgressIndicator() else {
            choices.forEach { choice ->
                val select = {
                    scope.launch {
                        busy = true
                        failed = false
                        saved = false
                        try { save(choice); saved = true } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true } finally { busy = false }
                    }
                    Unit
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = !busy, role = Role.RadioButton, onClick = select).testTag(tag(choice)), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = selected == choice, onClick = select, enabled = !busy)
                    Text(stringResource(label(choice)))
                }
            }
            if (saved) Text(stringResource(R.string.settings_saved), color = DealsGreen)
            if (failed) ErrorText(R.string.settings_save_error)
        }
    }
}

/**
 * Saves the trigger phrase (39.2) and holds the opt-in switch that listens for it (39.3). Saving
 * alone never starts the microphone; the switch does, and only from here in the unlocked hidden app.
 */
@Composable
fun TriggerPhraseRoute(
    settings: PrivateSettingsStore,
    modifier: Modifier = Modifier,
    listening: ListeningStatus = ListeningStatus.Off,
    onListeningChange: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val savedPhrase = settings.state.collectAsStateWithLifecycle().value.triggerPhrase
    val micGranted = rememberMicrophoneGranted()
    var phrase by remember { mutableStateOf("") }
    var ready by remember(settings) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(settings, retry) {
        failed = false
        try { settings.load(); phrase = settings.state.value.triggerPhrase; ready = true } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    fun save(clear: Boolean) {
        if (busy) return
        invalid = !clear && !PrivateSettingsStore.isValidTriggerPhrase(PrivateSettingsStore.normaliseTriggerPhrase(phrase))
        if (invalid) return
        scope.launch {
            busy = true
            failed = false
            saved = false
            try {
                if (clear) settings.clearTriggerPhrase() else settings.setTriggerPhrase(phrase)
                phrase = settings.state.value.triggerPhrase
                saved = true
            } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true } finally { busy = false }
        }
    }
    SettingsColumn(modifier) {
        Text(stringResource(R.string.settings_trigger_intro), color = DealsText)
        Text(stringResource(R.string.settings_trigger_not_listening), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        if (!ready && failed) {
            ErrorText(R.string.settings_load_error)
            OutlinedButton(onClick = { retry++ }) { Text(stringResource(R.string.settings_retry)) }
        } else if (!ready) CircularProgressIndicator() else {
            OutlinedTextField(value = phrase, onValueChange = { phrase = it.take(80); saved = false; invalid = false }, label = { Text(stringResource(R.string.settings_trigger_label)) }, placeholder = { Text(stringResource(R.string.settings_trigger_hint)) }, singleLine = true, enabled = !busy, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth().testTag("triggerPhrase"))
            if (invalid) ErrorText(R.string.settings_trigger_invalid)
            if (failed) ErrorText(R.string.settings_save_error)
            if (saved) Text(stringResource(R.string.settings_saved), color = DealsGreen, modifier = Modifier.testTag("triggerPhraseSaved"))
            Button(onClick = { save(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("triggerPhraseSave")) { Text(stringResource(R.string.settings_save)) }
            TextButton(onClick = { save(true) }, enabled = !busy && phrase.isNotEmpty(), modifier = Modifier.testTag("triggerPhraseClear")) { Text(stringResource(R.string.settings_trigger_clear)) }
            HorizontalDivider(color = DealsBorder)
            PhraseListeningToggle(phraseListeningUi(savedPhrase, micGranted, listening), onListeningChange)
        }
    }
}

/**
 * The short message in the compact satellite SOS (47.3, design doc 3.2.5.a.i): a preset or the
 * survivor's own words. It is chosen ahead of time because an SOS from the cover (alert code,
 * sound countdown) has no screen to ask on.
 */
@Composable
fun SosMessageRoute(settings: PrivateSettingsStore, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val savedMessage = settings.state.collectAsStateWithLifecycle().value.sosMessage
    val presets = SOS_MESSAGE_PRESETS.map { stringResource(it) }
    val customChoice = presets.size
    var choice by remember { mutableStateOf<Int?>(null) }
    var custom by remember { mutableStateOf("") }
    var ready by remember(settings) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(settings, retry) {
        failed = false
        try {
            settings.load()
            val selection = sosMessageSelection(settings.state.value.sosMessage, presets)
            choice = selection.choice
            custom = selection.custom
            ready = true
        } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    fun select(option: Int) {
        choice = option
        saved = false
        invalid = false
    }
    fun save() {
        if (busy) return
        val message = sosMessageToSave(choice, presets, custom)
        invalid = message == null
        if (message == null) return
        scope.launch {
            busy = true
            failed = false
            saved = false
            try {
                settings.setSosMessage(message)
                if (choice == customChoice) custom = settings.state.value.sosMessage
                saved = true
            } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true } finally { busy = false }
        }
    }
    SettingsColumn(modifier) {
        Text(stringResource(R.string.settings_sos_message_intro), color = DealsText)
        Text(stringResource(R.string.settings_sos_message_simulated), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        if (!ready && failed) {
            ErrorText(R.string.settings_load_error)
            OutlinedButton(onClick = { retry++ }) { Text(stringResource(R.string.settings_retry)) }
        } else if (!ready) CircularProgressIndicator() else {
            Text(
                stringResource(R.string.settings_sos_message_current, savedMessage.ifEmpty { CompactSos.DEFAULT_MESSAGE }),
                color = DealsGreen,
                modifier = Modifier.testTag("sosMessageCurrent"),
            )
            presets.forEachIndexed { index, preset ->
                SosMessageOption(preset, choice == index, !busy, "sosMessagePreset$index") { select(index) }
            }
            SosMessageOption(stringResource(R.string.settings_sos_message_custom), choice == customChoice, !busy, "sosMessageCustomChoice") {
                select(customChoice)
            }
            if (choice == customChoice) {
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it.take(CompactSos.MAX_MESSAGE_CHARS); saved = false; invalid = false },
                    label = { Text(stringResource(R.string.settings_sos_message_custom_label)) },
                    supportingText = { Text(stringResource(R.string.settings_sos_message_count, custom.length, CompactSos.MAX_MESSAGE_CHARS)) },
                    maxLines = 3,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().testTag("sosMessageCustom"),
                )
            }
            if (invalid) ErrorText(R.string.settings_sos_message_invalid)
            if (failed) ErrorText(R.string.settings_save_error)
            if (saved) Text(stringResource(R.string.settings_saved), color = DealsGreen, modifier = Modifier.testTag("sosMessageSaved"))
            Button(onClick = ::save, enabled = !busy && choice != null, modifier = Modifier.fillMaxWidth().testTag("sosMessageSave")) {
                Text(stringResource(R.string.settings_save))
            }
        }
    }
}

@Composable
private fun SosMessageOption(label: String, selected: Boolean, enabled: Boolean, tag: String, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.RadioButton, onClick = onSelect).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect, enabled = enabled)
        Text(label, Modifier.weight(1f))
    }
}

/** The preset satellite SOS messages (47.3), shown in the hidden app's language. */
internal val SOS_MESSAGE_PRESETS = listOf(
    R.string.settings_sos_message_preset_help,
    R.string.settings_sos_message_preset_call,
    R.string.settings_sos_message_preset_come,
    R.string.settings_sos_message_preset_check,
)

/** [choice] is a preset's index, `presets.size` for "Write my own", or null for nothing selected. */
internal data class SosMessageSelection(val choice: Int?, val custom: String)

/**
 * What the screen selects for the [saved] message: its preset, or "Write my own" holding it. With
 * nothing saved, the default is selected when it is one of the [presets] (always in English).
 * Presets are compared as sent, so "mí" in a Spanish preset matches a saved "mi".
 */
internal fun sosMessageSelection(saved: String, presets: List<String>): SosMessageSelection {
    val current = saved.ifEmpty { CompactSos.DEFAULT_MESSAGE }
    val preset = presets.map(CompactSos::normaliseMessage).indexOf(current)
    return when {
        preset >= 0 -> SosMessageSelection(preset, "")
        saved.isNotEmpty() -> SosMessageSelection(presets.size, saved)
        else -> SosMessageSelection(null, "")
    }
}

/** The message to save for [choice] (see [SosMessageSelection]), or null if it can't be sent. */
internal fun sosMessageToSave(choice: Int?, presets: List<String>, custom: String): String? {
    val message = when (choice) {
        null -> return null
        presets.size -> custom
        else -> presets.getOrNull(choice) ?: return null
    }
    return CompactSos.normaliseMessage(message).takeIf(CompactSos::isValidMessage)
}

/** What the "Listen for my phrase" switch shows (39.3); pure, so its states are unit tested. */
internal data class PhraseListeningUi(
    val checked: Boolean,
    val enabled: Boolean,
    /** Shown under the switch when it cannot be turned on yet. */
    val needsSetup: Boolean,
    @param:StringRes val status: Int,
    val statusIsError: Boolean,
)

/**
 * The switch can be turned on only with a valid saved phrase and the microphone permission. It
 * can always be turned off while listening, even if the phrase or the permission went away.
 */
internal fun phraseListeningUi(savedPhrase: String, micGranted: Boolean, listening: ListeningStatus): PhraseListeningUi {
    val checked = listening == ListeningStatus.Listening
    val ready = PrivateSettingsStore.isValidTriggerPhrase(savedPhrase) && micGranted
    return PhraseListeningUi(
        checked = checked,
        enabled = checked || ready,
        needsSetup = !ready && !checked,
        status = when (listening) {
            ListeningStatus.Listening -> R.string.settings_trigger_listen_on
            ListeningStatus.Off -> R.string.settings_trigger_listen_off
            ListeningStatus.Unavailable -> R.string.settings_trigger_listen_unavailable
        },
        statusIsError = listening == ListeningStatus.Unavailable,
    )
}

@Composable
private fun PhraseListeningToggle(ui: PhraseListeningUi, onListeningChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = ui.checked, enabled = ui.enabled, role = Role.Switch, onValueChange = onListeningChange)
            .testTag("phraseListeningToggle"),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_trigger_listen), style = MaterialTheme.typography.titleSmall, color = DealsText)
            Text(stringResource(R.string.settings_trigger_listen_detail), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        }
        // The row handles the toggle, so the switch itself is not separately focusable.
        Switch(checked = ui.checked, onCheckedChange = null, enabled = ui.enabled, modifier = Modifier.padding(start = 12.dp))
    }
    // The safety cost (39.1) is shown before the switch is used, not after.
    Text(stringResource(R.string.settings_trigger_listen_warning), style = MaterialTheme.typography.bodySmall, color = DealsText)
    if (ui.needsSetup) {
        Text(stringResource(R.string.settings_trigger_listen_needs_setup), style = MaterialTheme.typography.bodySmall, color = DealsMuted, modifier = Modifier.testTag("phraseListeningSetup"))
    }
    Text(
        stringResource(ui.status),
        color = if (ui.statusIsError) MaterialTheme.colorScheme.error else DealsGreen,
        modifier = Modifier.testTag("phraseListeningStatus"),
    )
}

/** RECORD_AUDIO, checked again whenever the screen resumes (it may be revoked in phone settings). */
@Composable
private fun rememberMicrophoneGranted(): Boolean {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun permissionGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(permissionGranted()) }
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = permissionGranted()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return granted
}

/**
 * Requests permission only after a user's tap. Listening starts only when the survivor turns on
 * sound alerts here ([onListeningChange]), never on its own (backlog 11.2 - 11.4). Reachable only
 * from the unlocked hidden app's Settings, never from the cover.
 */
@Composable
fun MicrophoneSettingsScreen(
    onPermissionChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    listening: ListeningStatus = ListeningStatus.Off,
    onListeningChange: (Boolean) -> Unit = {},
    shakeEnabled: Boolean = false,
    onShakeChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun permissionGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(permissionGranted()) }
    var denied by remember { mutableStateOf(false) }
    var shakeWantsMic by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        denied = !allowed
        if (shakeWantsMic) {
            shakeWantsMic = false
            if (allowed) onShakeChange(true)
        }
    }
    LaunchedEffect(granted) { onPermissionChanged(granted) }
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = permissionGranted()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    SettingsColumn(modifier) {
        Text(stringResource(R.string.settings_mic_cover_title), style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        Text(stringResource(R.string.settings_mic_cover_body), color = DealsText)
        Text(stringResource(R.string.settings_mic_private_notice), color = DealsMuted)
        Text(stringResource(R.string.settings_mic_not_running), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        Text(stringResource(if (granted) R.string.settings_mic_granted else R.string.settings_mic_missing), color = DealsGreen, modifier = Modifier.testTag("microphonePermissionState"))
        if (denied) ErrorText(R.string.settings_mic_denied)
        if (!granted) Button(onClick = { launcher.launch(Manifest.permission.RECORD_AUDIO) }, modifier = Modifier.fillMaxWidth().testTag("microphoneAllow")) { Text(stringResource(R.string.settings_mic_allow)) }
        if (granted) SoundAlertsToggle(listening, onListeningChange)
        ShakeVoiceNoteToggle(
            checked = shakeEnabled && granted,
            micGranted = granted,
            micDenied = denied && shakeWantsMic.not() && !granted,
            onChange = { on ->
                if (!on || granted) onShakeChange(on)
                else { shakeWantsMic = true; launcher.launch(Manifest.permission.RECORD_AUDIO) }
            },
        )
        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_mic_system_settings)) }
    }
}

/** #123: the shake switch. Turning it on without microphone permission asks for it first. */
@Composable
private fun ShakeVoiceNoteToggle(checked: Boolean, micGranted: Boolean, micDenied: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .testTag("shakeVoiceNoteToggle"),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.night_extras_shake_title), style = MaterialTheme.typography.titleSmall, color = DealsText)
            Text(stringResource(R.string.night_extras_shake_detail), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
    }
    Text(stringResource(R.string.night_extras_shake_legal), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
    if (!micGranted) {
        Text(
            stringResource(if (micDenied) R.string.night_extras_shake_mic_denied else R.string.night_extras_shake_mic_needed),
            style = MaterialTheme.typography.bodySmall,
            color = if (micDenied) MaterialTheme.colorScheme.error else DealsMuted,
            modifier = Modifier.testTag("shakeVoiceNoteMicNote"),
        )
    }
}

@Composable
private fun SoundAlertsToggle(listening: ListeningStatus, onListeningChange: (Boolean) -> Unit) {
    val on = listening == ListeningStatus.Listening
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = on, role = Role.Switch, onValueChange = onListeningChange)
            .testTag("soundAlertsToggle"),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_mic_listen), style = MaterialTheme.typography.titleSmall, color = DealsText)
            Text(stringResource(R.string.settings_mic_listen_detail), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        }
        // The row handles the toggle, so the switch itself is not separately focusable.
        Switch(checked = on, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
    }
    Text(
        stringResource(
            when (listening) {
                ListeningStatus.Listening -> R.string.settings_mic_listen_on
                ListeningStatus.Off -> R.string.settings_mic_listen_off
                ListeningStatus.Unavailable -> R.string.settings_mic_listen_unavailable
            },
        ),
        color = if (listening == ListeningStatus.Unavailable) MaterialTheme.colorScheme.error else DealsGreen,
        modifier = Modifier.testTag("soundAlertsStatus"),
    )
}

@Composable
private fun ErrorText(resource: Int) = Text(stringResource(resource), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("settingsError"))

@Composable
private fun SettingsColumn(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}
