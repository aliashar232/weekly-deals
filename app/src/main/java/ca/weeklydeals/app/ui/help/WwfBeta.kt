package ca.weeklydeals.app.ui.help

import androidx.compose.runtime.staticCompositionLocalOf
import ca.weeklydeals.app.data.settings.PrivateSettingsStore

internal val LocalBetaSettings = staticCompositionLocalOf<PrivateSettingsStore?> { null }
internal val LocalWorkerRoute = staticCompositionLocalOf<(() -> Unit)?> { null }

internal object WwfDangerCues {
    private val phrases = listOf("kill", "killed", "killing", "murder", "choke", "choking",
        "strangle", "strangled", "strangling", "gun", "firearm", "knife", "weapon", "hurt me",
        "hurt my child", "threaten", "threat", "following me", "tracking me", "stalking",
        "help me now", "in danger", "afraid to go home", "suicide", "overdose")
    private val pattern = Regex(phrases.joinToString("|") { phrase ->
        "\\b" + phrase.split(" ").joinToString("\\s+") { Regex.escape(it) } + "\\b"
    }, RegexOption.IGNORE_CASE)
    fun matches(message: String) = pattern.containsMatchIn(message)
}
