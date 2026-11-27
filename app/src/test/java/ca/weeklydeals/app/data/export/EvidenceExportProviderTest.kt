package ca.weeklydeals.app.data.export

import android.content.Intent
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EvidenceExportProviderTest {
    private val app get() = RuntimeEnvironment.getApplication()
    @After fun tearDown() { EvidenceExports.clearAll() }
    @Test fun `share grants only read access to one content URI and identifies PDF`() {
        val pdf = EvidenceExports.publish(app, "%PDF-test".toByteArray(), 1, 0)
        val share = evidenceShareIntent(pdf.uri)
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("application/pdf", share.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, share.flags)
        assertEquals(pdf.uri, share.clipData!!.getItemAt(0).uri)
        assertEquals(pdf.uri, share.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java))
        val preview = evidencePreviewIntent(pdf.uri)
        assertEquals(Intent.ACTION_VIEW, preview.action)
        assertEquals(pdf.uri, preview.data)
        assertEquals("application/pdf", preview.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, preview.flags)
        EvidenceExportProvider().query(pdf.uri, null, null, null, null).use {
            assertTrue(it.moveToFirst())
            val name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            assertTrue("Expected generic receipt filename, got $name", name.matches(Regex("^receipt-\\d{4}-\\d{2}-\\d{2}\\.pdf$")))
            assertEquals(9, it.getInt(it.getColumnIndexOrThrow(OpenableColumns.SIZE)))
        }
    }
    @Test fun `removing exports wipes bytes and denies later reads`() {
        val bytes = "%PDF-test".toByteArray()
        val pdf = EvidenceExports.publish(app, bytes, 1, 0)
        EvidenceExports.clearAll()
        assertTrue(bytes.all { it == 0.toByte() })
        assertThrows(FileNotFoundException::class.java) { EvidenceExports.size(pdf.uri) }
    }
    @Test fun `expired export is unavailable and wiped even before timer callback`() {
        val bytes = "%PDF-test".toByteArray()
        val pdf = EvidenceExports.publish(app, bytes, 1, 0)
        ShadowSystemClock.advanceBy(Duration.ofMillis(EvidenceExports.LIFETIME_MILLIS + 1))
        assertThrows(FileNotFoundException::class.java) { EvidenceExports.size(pdf.uri) }
        assertTrue(bytes.all { it == 0.toByte() })
    }
    @Test fun `new export revokes previous export and opaque path changes`() {
        val oldBytes = byteArrayOf(1, 2)
        val first = EvidenceExports.publish(app, oldBytes, 1, 0)
        val second = EvidenceExports.publish(app, byteArrayOf(3, 4), 1, 0)
        assertNotEquals(first.uri, second.uri)
        assertTrue(oldBytes.all { it == 0.toByte() })
        assertThrows(FileNotFoundException::class.java) { EvidenceExports.size(first.uri) }
        assertEquals(2, EvidenceExports.size(second.uri))
        assertThrows(FileNotFoundException::class.java) { EvidenceExportProvider().openFile(second.uri, "rw") }
    }
    @Test fun `PDF output stops at configured memory limit`() {
        val buffer = EvidencePdfBuffer()
        try {
            val block = ByteArray(1024 * 1024)
            repeat(24) { buffer.write(block) }
            assertThrows(EvidenceExportTooLarge::class.java) { buffer.write(1) }
        } finally { buffer.wipe() }
        assertEquals(0, buffer.size())
    }
}
