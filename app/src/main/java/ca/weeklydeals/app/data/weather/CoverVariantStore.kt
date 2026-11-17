package ca.weeklydeals.app.data.weather

import android.content.SharedPreferences

/**
 * The chosen cover, in plain preferences because it must be readable while the app is locked.
 * The key name is neutral on purpose; the value is only "DEALS" or "WEATHER".
 */
class CoverVariantStore(private val prefs: SharedPreferences) {
    fun get(): CoverVariant {
        val stored = prefs.getString(KEY, null)
        return CoverVariant.entries.firstOrNull { it.name == stored } ?: CoverVariant.DEALS
    }

    fun set(variant: CoverVariant) {
        prefs.edit().putString(KEY, variant.name).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    companion object {
        const val PREFS_NAME = "display_prefs"
        const val KEY = "layout"
    }
}
