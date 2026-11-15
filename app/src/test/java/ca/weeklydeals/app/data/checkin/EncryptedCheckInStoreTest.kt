package ca.weeklydeals.app.data.checkin

import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.location.LocationReading
import java.io.File
import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EncryptedCheckInStoreTest {
    @get:Rule val directory = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val keys = WrapKeyProvider { key }
    private fun file() = File(directory.root, EncryptedCheckInStore.FILE_NAME)
    private fun store() = EncryptedCheckInStore(file(), keys)
    private val plan = CheckInPlan("id", "private-owner", 1000, 121000, 61000, "private appointment", LocationReading(53.5, -113.5, 20.0, 500))

    @Test fun `note account and location round trip without plaintext on disk`() {
        store().write(plan); val text = file().readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(text.contains("private appointment")); assertFalse(text.contains("private-owner"))
        assertEquals(plan, store().read())
    }
    @Test fun `terminal phase reminder and no location survive reopening`() {
        val value = plan.copy(location = null, reminded = true, phase = CheckInPhase.CHECKED_IN)
        store().write(value); assertEquals(value, store().read())
    }
    @Test fun `tampered or truncated ciphertext is rejected`() {
        store().write(plan); val bytes = file().readBytes(); bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte(); file().writeBytes(bytes)
        assertTrue(runCatching { store().read() }.isFailure)
        file().writeBytes(byteArrayOf(1, 2)); assertTrue(runCatching { store().read() }.isFailure)
    }
    @Test fun `clear removes persisted private note`() {
        store().write(plan); store().write(null); assertFalse(file().exists()); assertNull(store().read())
    }
}
