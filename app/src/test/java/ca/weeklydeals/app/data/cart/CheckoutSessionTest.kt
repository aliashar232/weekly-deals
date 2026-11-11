package ca.weeklydeals.app.data.cart

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CheckoutSessionTest {
    private val preferences = RuntimeEnvironment.getApplication()
        .getSharedPreferences("checkout_session_test", Context.MODE_PRIVATE)
    private var wipes = 0
    private var failWipe = false
    private val session = CheckoutSession(preferences) {
        wipes++
        if (failWipe) error("WebView unavailable")
    }

    @Before
    fun clear() {
        preferences.edit().clear().commit()
    }

    @Test
    fun `an ordinary start does not touch WebView`() {
        session.clearIfLeftOpen()

        assertEquals(0, wipes)
    }

    @Test
    fun `a start after checkout was left open wipes once`() {
        session.markOpened()

        session.clearIfLeftOpen()
        session.clearIfLeftOpen()

        assertEquals(1, wipes)
    }

    @Test
    fun `closing checkout wipes and clears the flag`() {
        session.markOpened()

        session.clear()
        session.clearIfLeftOpen()

        assertEquals(1, wipes)
    }

    @Test
    fun `a failed wipe still clears the flag so start-up never loops on it`() {
        session.markOpened()
        failWipe = true

        assertThrows(IllegalStateException::class.java) { session.clear() }
        session.clearIfLeftOpen()

        assertEquals(1, wipes)
    }
}
