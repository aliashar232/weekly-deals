package ca.weeklydeals.app.ui.cover

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.weather.CoverVariant
import ca.weeklydeals.app.data.weather.CoverVariantStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Story #103: companion mode stores safely and its PIN field feeds the same cover gate. */
@RunWith(RobolectricTestRunner::class)
class CompanionModeTest {
    private fun store(): CoverVariantStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return CoverVariantStore(context.getSharedPreferences(CoverVariantStore.PREFS_NAME, Context.MODE_PRIVATE))
    }

    @Test fun companionChoiceSurvivesAndCanBeRestored() {
        val s = store()
        s.set(CoverVariant.COMPANION)
        assertEquals(CoverVariant.COMPANION, s.get())
        s.set(CoverVariant.DEALS)
        assertEquals(CoverVariant.DEALS, s.get())
    }

    @Test fun storedValueStaysNeutral() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        store().set(CoverVariant.COMPANION)
        val raw = context.getSharedPreferences(CoverVariantStore.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(CoverVariantStore.KEY, null)
        assertEquals("COMPANION", raw)
    }

    @Test fun pinFieldKeepsOnlySixDigits() {
        assertEquals("123456", CompanionPin.clean("12a3-45 678"))
        assertEquals("", CompanionPin.clean("abc"))
    }

    @Test fun onlyCompletePinsCanBeSubmitted() {
        assertTrue(CompanionPin.isComplete("000000"))
        assertFalse(CompanionPin.isComplete("12345"))
        assertFalse(CompanionPin.isComplete("12345x"))
    }

    @Test fun gateInputMatchesTheCoverCodeFormat() {
        assertTrue(PasscodeGate.CODE.matches(CompanionPin.toGateInput("482913")))
    }
}
