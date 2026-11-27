package ca.weeklydeals.app.ui.resources

import android.content.ClipboardManager
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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

    @Test fun websiteUsesBrowsableHttpsIntentAndPrivateUrl() {
        val intent = ResourceLinks.website("https://example.org/support")!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://example.org/support", intent.data.toString())
        assertTrue(intent.categories.contains(Intent.CATEGORY_BROWSABLE))
        assertEquals("https://example.org/support", ResourceLinks.privateWebsiteUrl("  https://example.org/support  "))
    }

    @Test fun unsafeOrMissingLinksAreRejected() {
        listOf(null, "", "tel:123", "555;123", "*123#", "+").forEach { assertNull(ResourceLinks.dial(it)) }
        listOf(null, "", "http://example.org", "javascript:alert(1)", "file:///secret", "https://", "https://user:pass@example.org",
            "https://example.org/a b").forEach {
            assertNull(ResourceLinks.website(it))
            assertNull(ResourceLinks.privateWebsiteUrl(it))
        }
    }

    @Test fun externalLinkNoticeShowsOnceThenLaunchesDirectly() {
        var acknowledged = false
        val gate = ExternalLinkNoticeGate(
            isAcknowledged = { acknowledged },
            markAcknowledged = { acknowledged = true },
        )
        val launched = mutableListOf<Intent>()
        val dialIntent = ResourceLinks.dial("310-1818")!!

        val first = gate.request(ExternalLinkKind.CALL, dialIntent, "310-1818", launched::add)
        assertNotNull(first)
        assertEquals(ExternalLinkKind.CALL, first!!.kind)
        assertEquals("310-1818", first.copyableValue)
        assertTrue(launched.isEmpty())

        gate.confirmAndOpen(first, launched::add)
        assertTrue(acknowledged)
        assertEquals(listOf(dialIntent), launched)

        val webIntent = ResourceLinks.website("https://acws.ca/")!!
        val second = gate.request(ExternalLinkKind.WEBSITE, webIntent, "https://acws.ca/", launched::add)
        assertNull(second)
        assertEquals(listOf(dialIntent, webIntent), launched)
    }

    @Test fun copyToClipboardStoresNumberAndPersistsNoticePerContext() {
        val app = RuntimeEnvironment.getApplication()
        assertTrue(ResourceLinks.copyToClipboard(app, "310-1818"))
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        assertEquals("310-1818", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        val gate = ExternalLinkNoticeGate.forContext(app)
        val intent = ResourceLinks.dial("310-1818")!!
        val pending = gate.request(ExternalLinkKind.CALL, intent, "310-1818") {}
        assertNotNull(pending)
        gate.confirmAndOpen(pending!!) {}
        val after = ExternalLinkNoticeGate.forContext(app).request(ExternalLinkKind.CALL, intent, "310-1818") {}
        assertNull(after)
    }
}