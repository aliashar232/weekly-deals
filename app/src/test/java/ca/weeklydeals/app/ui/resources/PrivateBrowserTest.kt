package ca.weeklydeals.app.ui.resources

import android.content.Context
import ca.weeklydeals.app.ui.cover.BackgroundTimeout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrivateBrowserTest {
    @Test fun allowsHttpsUrlsOnly() {
        listOf(
            "https://www.alberta.ca/family-violence",
            "https://acws.ca/",
            "https://www.macewan.ca/campus-life/campus-services/health-wellness/",
            "HTTPS://example.org:8443/help?lang=en#top",
            "  https://winhouse.org/contact  ",
        ).forEach { url ->
            assertTrue("Expected allowed: $url", PrivateBrowserPolicy.allows(url))
            assertEquals(url.trim(), PrivateBrowserPolicy.normalizeUrl(url))
        }
    }

    @Test fun rejectsNonHttpsAndUnsafeUrls() {
        listOf(
            null,
            "",
            "   ",
            "http://example.org",
            "http://www.alberta.ca/family-violence",
            "javascript:alert(1)",
            "file:///data/local/tmp/secret",
            "content://ca.weeklydeals.app.provider/doc",
            "intent://example.org/#Intent;scheme=https;end",
            "tel:3101818",
            "mailto:help@example.org",
            "data:text/html,<h1>hi</h1>",
            "https://",
            "https:///path",
            "https://:443/path",
            "https://user:pass@example.org",
            "https://example.org/a b",
            "https://.example.org",
            "https://example.org.",
        ).forEach { url ->
            assertFalse("Expected rejected: $url", PrivateBrowserPolicy.allows(url))
            assertNull("Expected null normalized: $url", PrivateBrowserPolicy.normalizeUrl(url))
        }
    }

    @Test fun sessionWipeRunsOnCloseAndClearsOpenFlag() {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("private_browser_test_close", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        var wipes = 0
        val session = PrivateBrowserSession(prefs) { wipes++ }

        session.markOpened()
        session.clear()
        assertEquals(1, wipes)

        // Subsequent start should not wipe again because close already wiped cleanly.
        session.clearIfLeftOpen()
        assertEquals(1, wipes)
    }

    @Test fun sessionWipesOnNextStartIfKilledWhileOpen() {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("private_browser_test_killed", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        var wipes = 0
        val firstRun = PrivateBrowserSession(prefs) { wipes++ }
        firstRun.markOpened()
        assertEquals(0, wipes)

        // Simulate app process killed before close, then restarted.
        val nextStart = PrivateBrowserSession(prefs) { wipes++ }
        nextStart.clearIfLeftOpen()
        assertEquals(1, wipes)

        // Normal start afterwards does not wipe again.
        nextStart.clearIfLeftOpen()
        assertEquals(1, wipes)
    }

    @Test fun normalStartDoesNotWipeWhenBrowserNeverOpened() {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("private_browser_test_clean", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        var wipes = 0
        val session = PrivateBrowserSession(prefs) { wipes++ }

        session.clearIfLeftOpen()
        assertEquals(0, wipes)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun backgroundTimeoutWipesSessionAfterTwoMinutes() = runTest {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("private_browser_test_timeout", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        var wipes = 0
        var closed = false
        val session = PrivateBrowserSession(prefs) { wipes++ }
        session.markOpened()

        val timeout = BackgroundTimeout(this) {
            session.clear()
            closed = true
        }

        timeout.onBackground()
        advanceTimeBy(BackgroundTimeout.CHECKOUT_BACKGROUND_LIMIT_MS - 1_000L)
        runCurrent()
        assertFalse(closed)
        assertEquals(0, wipes)

        advanceTimeBy(1_000L)
        runCurrent()
        assertTrue(closed)
        assertEquals(1, wipes)
    }
}
