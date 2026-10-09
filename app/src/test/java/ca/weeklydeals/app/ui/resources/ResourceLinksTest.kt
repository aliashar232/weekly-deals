package ca.weeklydeals.app.ui.resources

import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ResourceLinksTest {
    @Test fun callOpensDialerInsteadOfPlacingCall() {
        val intent = ResourceLinks.dial("+1 (780) 555-0100")!!
        assertEquals(Intent.ACTION_DIAL, intent.action)
        assertEquals("tel", intent.data!!.scheme)
        assertEquals("+17805550100", intent.data!!.schemeSpecificPart)
    }

    @Test fun websiteUsesBrowsableHttpIntent() {
        val intent = ResourceLinks.website("https://example.org/support")!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://example.org/support", intent.data.toString())
        assertTrue(intent.categories.contains(Intent.CATEGORY_BROWSABLE))
    }

    @Test fun unsafeOrMissingLinksAreRejected() {
        listOf(null, "", "tel:123", "555;123", "*123#", "+").forEach { assertNull(ResourceLinks.dial(it)) }
        listOf(null, "", "javascript:alert(1)", "file:///secret", "https://", "https://user:pass@example.org",
            "https://example.org/a b").forEach { assertNull(ResourceLinks.website(it)) }
    }
}