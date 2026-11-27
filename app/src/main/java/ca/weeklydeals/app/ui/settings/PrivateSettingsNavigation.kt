package ca.weeklydeals.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import ca.weeklydeals.app.R
import kotlinx.coroutines.launch
import ca.weeklydeals.app.data.repository.UnlockHistoryRepository
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.ui.export.EvidenceExportRoute
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.data.sound.ListeningStatus

private enum class SettingsPage { Home, SosMessage, History, Language, Theme, Trigger, Microphone, Export, Disguise, Erase, Demo }

@Composable
fun PrivateSettingsNavigation(
    settings: PrivateSettingsStore,
    history: UnlockHistoryRepository?,
    verifyPin: suspend (String) -> Boolean,
    eraseData: suspend () -> Boolean,
    onErased: (Boolean) -> Unit,
    onChangePin: () -> Unit,
    onAlertCode: () -> Unit,
    onDuress: () -> Unit = {},
    onCoDesign: () -> Unit = {},
    modifier: Modifier = Modifier,
    soundListening: ListeningStatus = ListeningStatus.Off,
    onSoundListeningChange: (Boolean) -> Unit = {},
    phraseListening: ListeningStatus = ListeningStatus.Off,
    onPhraseListeningChange: (Boolean) -> Unit = {},
    notes: NoteRepository? = null,
    coverVariant: ca.weeklydeals.app.data.weather.CoverVariant = ca.weeklydeals.app.data.weather.CoverVariant.DEALS,
    onCoverVariantChange: (ca.weeklydeals.app.data.weather.CoverVariant) -> Unit = {},
    demo: ca.weeklydeals.app.core.DemoSeeder? = null,
    onDemoApplied: () -> Unit = {},
) {
    var page by remember { mutableStateOf(SettingsPage.Home) }
    val settingsState by settings.state.collectAsState()
    val settingsScope = rememberCoroutineScope()
    BackHandler(page != SettingsPage.Home) { page = SettingsPage.Home }
    Column(modifier) {
        if (page != SettingsPage.Home) TextButton(onClick = { page = SettingsPage.Home }, Modifier.testTag("privateSettingsBack")) {
            Text(stringResource(R.string.private_back_settings))
        }
        // Debug builds only (story #104): the demo stories entry sits above the settings list.
        if (page == SettingsPage.Home && demo != null) TextButton(
            onClick = { page = SettingsPage.Demo },
            modifier = Modifier.testTag("settingsDemo"),
        ) { Text(stringResource(R.string.demo_entry)) }
        when (page) {
            SettingsPage.Home -> SprintSettingsScreen(onChangePin, onAlertCode, { page = SettingsPage.SosMessage },
                { page = SettingsPage.History }, { page = SettingsPage.Language }, { page = SettingsPage.Theme },
                { page = SettingsPage.Trigger }, { page = SettingsPage.Microphone }, { page = SettingsPage.Erase }, Modifier.weight(1f),
                onExportEvidence = { page = SettingsPage.Export },
                onDisguise = { page = SettingsPage.Disguise },
                onDuress = onDuress,
                onCoDesign = onCoDesign)
            SettingsPage.Demo -> if (demo != null) DemoDataScreen(demo, onDemoApplied, Modifier.weight(1f))
            SettingsPage.Disguise -> DisguiseSettingsScreen(coverVariant, onCoverVariantChange, Modifier.weight(1f))
            SettingsPage.SosMessage -> SosMessageRoute(settings, Modifier.weight(1f))
            SettingsPage.History -> if (history != null) LoginHistoryRoute(history, Modifier.weight(1f))
                else Text(stringResource(R.string.private_history_unavailable))
            SettingsPage.Language -> HiddenLanguageRoute(settings, Modifier.weight(1f))
            SettingsPage.Theme -> HiddenThemeRoute(settings, Modifier.weight(1f))
            SettingsPage.Trigger -> TriggerPhraseRoute(settings, Modifier.weight(1f), phraseListening, onPhraseListeningChange)
            SettingsPage.Microphone -> MicrophoneSettingsScreen(
                modifier = Modifier.weight(1f),
                shakeEnabled = settingsState.shakeVoiceNote,
                onShakeChange = { on -> settingsScope.launch { runCatching { settings.setShakeVoiceNote(on) } } },
                listening = soundListening,
                onListeningChange = onSoundListeningChange,
            )
            SettingsPage.Erase -> EraseDataRoute(verifyPin, eraseData, onErased, Modifier.weight(1f))
            SettingsPage.Export -> if (notes != null) EvidenceExportRoute(notes, verifyPin, Modifier.weight(1f))
                else Text(stringResource(R.string.evidence_unavailable))
        }
    }
}
