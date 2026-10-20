package ca.weeklydeals.app.data.crypto

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class KeyManagerTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var dir: File
    private lateinit var gateFile: File
    private lateinit var keyManager: KeyManager

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("deals-keymanager").toFile()
        gateFile = File(dir, KeyManager.GATE_FILE_NAME)
        keyManager = KeyManager(context, gateFile, wrapKeys)
        // PBKDF2 at 600 000 iterations takes seconds on the JVM, so setUp(PIN) runs once per test
        // class: the first test stores the resulting gate.bin and later tests copy it into their
        // own temp directory. Every unlock(PIN) below still pays one real derivation.
        val stored = template
        if (stored == null) {
            keyManager.setUp(PIN)
            template = gateFile.readBytes()
        } else {
            gateFile.writeBytes(stored)
        }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `isSetUp is false before setUp and true after`() {
        val fresh = KeyManager(context, File(dir, "fresh/${KeyManager.GATE_FILE_NAME}"), wrapKeys)
        assertFalse(fresh.isSetUp())

        fresh.setUp(PIN)

        assertTrue(fresh.isSetUp())
        assertEquals(KeyManager.KEY_BYTES, fresh.unlock(PIN)?.size)
    }

    @Test
    fun `a wrong pin returns null and the right pin returns a key`() {
        assertNull(keyManager.unlock(WRONG_PIN))
        assertNotNull(keyManager.unlock(PIN))
    }

    @Test
    fun `the right pin returns the same 32-byte key on every unlock`() {
        val first = keyManager.unlock(PIN)!!
        val second = keyManager.unlock(PIN)!!

        assertEquals(KeyManager.KEY_BYTES, first.size)
        assertArrayEquals(first, second)
    }

    @Test
    fun `zero-filling a returned key does not affect a later unlock`() {
        val first = keyManager.unlock(PIN)!!
        val expected = first.copyOf()

        Arrays.fill(first, 0)
        val second = keyManager.unlock(PIN)!!

        assertArrayEquals(expected, second)
        assertFalse(second.all { it == 0.toByte() })
    }

    @Test
    fun `a missing gate file returns null`() {
        assertTrue(gateFile.delete())

        assertFalse(keyManager.isSetUp())
        assertNull(keyManager.unlock(PIN))
    }

    @Test
    fun `a gate file truncated to half its length returns null`() {
        val bytes = gateFile.readBytes()
        gateFile.writeBytes(bytes.copyOf(bytes.size / 2))

        assertNull(keyManager.unlock(PIN))
    }

    @Test
    fun `a gate file of junk bytes returns null`() {
        gateFile.writeBytes(ByteArray(64).also(SecureRandom()::nextBytes))

        assertNull(keyManager.unlock(PIN))
    }

    @Test
    fun `a gate file with a flipped ciphertext byte returns null`() {
        val bytes = gateFile.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0x01).toByte()
        gateFile.writeBytes(bytes)

        assertNull(keyManager.unlock(PIN))
    }

    @Test
    fun `rewrap moves the same key to the new pin and the old pin stops working`() {
        val before = keyManager.unlock(PIN)!!
        val oldGate = gateFile.readBytes()

        assertTrue(keyManager.rewrap(PIN, NEW_PIN))

        assertFalse(gateFile.readBytes().contentEquals(oldGate))
        assertNull(keyManager.unlock(PIN))
        assertArrayEquals(before, keyManager.unlock(NEW_PIN))
    }

    @Test
    fun `rewrap with a wrong current pin changes nothing`() {
        val oldGate = gateFile.readBytes()

        assertFalse(keyManager.rewrap(WRONG_PIN, NEW_PIN))

        assertArrayEquals(oldGate, gateFile.readBytes())
        assertNull(keyManager.unlock(NEW_PIN))
    }

    @Test
    fun `rewrap without a stored key fails and creates nothing`() {
        val fresh = KeyManager(context, File(dir, "fresh/${KeyManager.GATE_FILE_NAME}"), wrapKeys)

        assertFalse(fresh.rewrap(PIN, NEW_PIN))
        assertFalse(fresh.isSetUp())
    }

    @Test
    fun `a KeyManager on a fresh temp file is not set up and cannot unlock`() {
        val fresh = KeyManager(context, File(dir, "other-${KeyManager.GATE_FILE_NAME}"), wrapKeys)

        assertFalse(fresh.isSetUp())
        assertNull(fresh.unlock(PIN))
    }

    companion object {
        private const val PIN = "482913"
        private const val WRONG_PIN = "000000"
        private const val NEW_PIN = "715264"

        /**
         * Software stand-in for the AndroidKeyStore. KeyManager asks for [KeyManager.WRAP_ALIAS] in
         * both setUp and unlock, so the provider must return the same key every time; it is shared
         * by the whole class because [template] was wrapped under it.
         */
        private val wrapKey: SecretKey = KeyGenerator.getInstance("AES")
            .apply { init(256, SecureRandom()) }
            .generateKey()
        private val wrapKeys = WrapKeyProvider { wrapKey }

        /** gate.bin bytes from the single setUp(PIN) of this class. */
        private var template: ByteArray? = null
    }
}
