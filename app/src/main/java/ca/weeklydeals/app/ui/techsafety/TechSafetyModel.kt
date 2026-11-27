package ca.weeklydeals.app.ui.techsafety

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.annotation.StringRes
import ca.weeklydeals.app.R

enum class TechSafetySettingsTarget {
    ACCESSIBILITY,
    SECURITY,
    LOCATION,
    ACCOUNTS,
    BLUETOOTH,
    APPS,
}

data class TechSafetyStep(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val whyRes: Int,
    @StringRes val howToCheckRes: Int,
    val settingsTarget: TechSafetySettingsTarget,
    @StringRes val settingsButtonRes: Int,
)

/**
 * Guided phone safety checkup steps adapted from Tech Safety Canada's checklist (#96).
 * All steps are offline and stored locally only.
 */
object TechSafetyChecklist {
    val steps: List<TechSafetyStep> = listOf(
        TechSafetyStep(
            id = "monitoring_apps",
            titleRes = R.string.tech_safety_step_monitoring_title,
            whyRes = R.string.tech_safety_step_monitoring_why,
            howToCheckRes = R.string.tech_safety_step_monitoring_how,
            settingsTarget = TechSafetySettingsTarget.ACCESSIBILITY,
            settingsButtonRes = R.string.tech_safety_open_accessibility,
        ),
        TechSafetyStep(
            id = "find_my_device",
            titleRes = R.string.tech_safety_step_find_my_title,
            whyRes = R.string.tech_safety_step_find_my_why,
            howToCheckRes = R.string.tech_safety_step_find_my_how,
            settingsTarget = TechSafetySettingsTarget.SECURITY,
            settingsButtonRes = R.string.tech_safety_open_security,
        ),
        TechSafetyStep(
            id = "location_sharing",
            titleRes = R.string.tech_safety_step_location_title,
            whyRes = R.string.tech_safety_step_location_why,
            howToCheckRes = R.string.tech_safety_step_location_how,
            settingsTarget = TechSafetySettingsTarget.LOCATION,
            settingsButtonRes = R.string.tech_safety_open_location,
        ),
        TechSafetyStep(
            id = "shared_accounts",
            titleRes = R.string.tech_safety_step_accounts_title,
            whyRes = R.string.tech_safety_step_accounts_why,
            howToCheckRes = R.string.tech_safety_step_accounts_how,
            settingsTarget = TechSafetySettingsTarget.ACCOUNTS,
            settingsButtonRes = R.string.tech_safety_open_accounts,
        ),
        TechSafetyStep(
            id = "bluetooth_trackers",
            titleRes = R.string.tech_safety_step_trackers_title,
            whyRes = R.string.tech_safety_step_trackers_why,
            howToCheckRes = R.string.tech_safety_step_trackers_how,
            settingsTarget = TechSafetySettingsTarget.BLUETOOTH,
            settingsButtonRes = R.string.tech_safety_open_bluetooth,
        ),
        TechSafetyStep(
            id = "cloud_photos",
            titleRes = R.string.tech_safety_step_photos_title,
            whyRes = R.string.tech_safety_step_photos_why,
            howToCheckRes = R.string.tech_safety_step_photos_how,
            settingsTarget = TechSafetySettingsTarget.APPS,
            settingsButtonRes = R.string.tech_safety_open_apps,
        ),
        TechSafetyStep(
            id = "saved_passwords",
            titleRes = R.string.tech_safety_step_passwords_title,
            whyRes = R.string.tech_safety_step_passwords_why,
            howToCheckRes = R.string.tech_safety_step_passwords_how,
            settingsTarget = TechSafetySettingsTarget.SECURITY,
            settingsButtonRes = R.string.tech_safety_open_security,
        ),
        TechSafetyStep(
            id = "sim_carrier_pin",
            titleRes = R.string.tech_safety_step_sim_title,
            whyRes = R.string.tech_safety_step_sim_why,
            howToCheckRes = R.string.tech_safety_step_sim_how,
            settingsTarget = TechSafetySettingsTarget.SECURITY,
            settingsButtonRes = R.string.tech_safety_open_security,
        ),
        TechSafetyStep(
            id = "screen_lock",
            titleRes = R.string.tech_safety_step_lock_title,
            whyRes = R.string.tech_safety_step_lock_why,
            howToCheckRes = R.string.tech_safety_step_lock_how,
            settingsTarget = TechSafetySettingsTarget.SECURITY,
            settingsButtonRes = R.string.tech_safety_open_security,
        ),
    )

    fun toggleStep(checkedIds: Set<String>, stepId: String): Set<String> =
        if (stepId in checkedIds) checkedIds - stepId else checkedIds + stepId
}

object TechSafetySettingsIntents {
    fun intentChain(target: TechSafetySettingsTarget): List<Intent> {
        val actions = when (target) {
            TechSafetySettingsTarget.ACCESSIBILITY -> listOf(
                Settings.ACTION_ACCESSIBILITY_SETTINGS,
                Settings.ACTION_SETTINGS,
            )
            TechSafetySettingsTarget.SECURITY -> listOf(
                Settings.ACTION_SECURITY_SETTINGS,
                Settings.ACTION_SETTINGS,
            )
            TechSafetySettingsTarget.LOCATION -> listOf(
                Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                Settings.ACTION_SETTINGS,
            )
            TechSafetySettingsTarget.ACCOUNTS -> listOf(
                Settings.ACTION_SYNC_SETTINGS,
                Settings.ACTION_SETTINGS,
            )
            TechSafetySettingsTarget.BLUETOOTH -> listOf(
                Settings.ACTION_BLUETOOTH_SETTINGS,
                Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                Settings.ACTION_SETTINGS,
            )
            TechSafetySettingsTarget.APPS -> listOf(
                Settings.ACTION_APPLICATION_SETTINGS,
                Settings.ACTION_SETTINGS,
            )
        }
        return actions.map { action -> Intent(action) }
    }

    fun open(context: Context, target: TechSafetySettingsTarget): Boolean {
        for (intent in intentChain(target)) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try the next fallback.
            } catch (_: SecurityException) {
                // Try the next fallback.
            }
        }
        return false
    }
}

/** Local persistence for completed checklist ticks; cleared by LocalDataEraser. */
class TechSafetyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadChecked(): Set<String> =
        prefs.getStringSet(KEY_CHECKED, emptySet()).orEmpty().toSet()

    fun saveChecked(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_CHECKED, ids.toSet()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_CHECKED).apply()
    }

    companion object {
        const val PREFS_NAME = "tech_safety_checkup"
        private const val KEY_CHECKED = "checked_steps"
    }
}
