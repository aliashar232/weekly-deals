package ca.weeklydeals.app.data.crypto

import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PendingAttemptsTest {

    private lateinit var dir: File
    private lateinit var file: File
    private lateinit var attempts: PendingAttempts

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("deals-attempts").toFile()
        file = File(dir, PendingAttempts.FILE_NAME)
        attempts = PendingAttempts(file, WrapKeyProvider { wrapKey })
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `no file means no attempts`() {
        assertEquals(emptyList<Long>(), attempts.read())
    }

    @Test
    fun `times come back oldest first`() {
        attempts.add(1_000L)
        attempts.add(2_000L)
        attempts.add(3_000L)

        assertEquals(listOf(1_000L, 2_000L, 3_000L), attempts.read())
    }

    @Test
    fun `only the newest 50 are kept`() {
        repeat(60) { attempts.add(it.toLong()) }

        assertEquals((10L until 60L).toList(), attempts.read())
    }

    @Test
    fun `the file is encrypted`() {
        val at = 1_760_000_000_123L
        attempts.add(at)

        val bytes = file.readBytes()
        val plain = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(at).array()
        assertFalse(bytes.asList().windowed(plain.size).any { it == plain.asList() })
    }

    @Test
    fun `a file from another device key reads as no attempts`() {
        attempts.add(1_000L)
        val otherKey = newKey()

        assertEquals(emptyList<Long>(), PendingAttempts(file, WrapKeyProvider { otherKey }).read())
    }

    @Test
    fun `a corrupt file reads as no attempts and can be written again`() {
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(emptyList<Long>(), attempts.read())

        attempts.add(5_000L)
        assertEquals(listOf(5_000L), attempts.read())
    }

    @Test
    fun `an unavailable Keystore drops the time without throwing`() {
        val broken = PendingAttempts(file, WrapKeyProvider { throw IllegalStateException("no keystore") })

        broken.add(1_000L)

        assertEquals(emptyList<Long>(), broken.read())
        assertFalse(file.exists())
    }

    @Test
    fun `clear empties the queue`() {
        attempts.add(1_000L)

        attempts.clear()

        assertFalse(file.exists())
        assertTrue(attempts.read().isEmpty())
    }

    private companion object {
        fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()

        val wrapKey: SecretKey = newKey()
    }
}
