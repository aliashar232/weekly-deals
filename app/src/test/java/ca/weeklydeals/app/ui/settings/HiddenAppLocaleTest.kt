package ca.weeklydeals.app.ui.settings

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.settings.HiddenAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class HiddenAppLocaleTest {
    @Test fun `Spanish private resources do not change the cover context or device configuration`() {
        val cover = RuntimeEnvironment.getApplication()
        val device = Configuration(cover.resources.configuration)
        val originalTags = device.locales.toLanguageTags()
        val coverLanguageLabel = cover.getString(R.string.settings_language)
        val privateConfiguration = hiddenAppConfiguration(device, HiddenAppLanguage.SPANISH)
        val privateContext = ContextThemeWrapper(cover, 0).apply { applyOverrideConfiguration(privateConfiguration) }

        assertEquals("es", privateConfiguration.locales[0].language)
        assertEquals("Idioma", privateContext.getString(R.string.settings_language))
        assertEquals(originalTags, device.locales.toLanguageTags())
        assertEquals(originalTags, cover.resources.configuration.locales.toLanguageTags())
        assertEquals(coverLanguageLabel, cover.getString(R.string.settings_language))
    }

    @Test fun `follow phone returns an independent configuration with the same locale`() {
        val device = RuntimeEnvironment.getApplication().resources.configuration
        val hidden = hiddenAppConfiguration(device, HiddenAppLanguage.DEVICE)
        assertNotSame(device, hidden)
        assertEquals(device.locales, hidden.locales)
    }
}
