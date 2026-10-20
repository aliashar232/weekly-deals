package ca.weeklydeals.app.data.crypto

import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertCodeTest {

    private val dir = Files.createTempDirectory("deals-alert-code").toFile()
    private val file = File(dir, AlertCode.FILE_NAME)
    private val alertCode = AlertCode(file, wrapKeys)

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `nothing matches before a code is set`() {
        assertFalse(alertCode.isSet())
        assertFalse(alertCode.matches(CODE))
    }

    @Test
    fun `the saved code matches and any other code does not`() {
        alertCode.set(CODE)

        assertTrue(alertCode.isSet())
        assertTrue(alertCode.matches(CODE))
        assertFalse(alertCode.matches("135792"))
        assertFalse(alertCode.matches(""))
    }

    @Test
    fun `changing the code replaces the old one`() {
        alertCode.set(CODE)
        alertCode.set("135790")

        assertFalse(alertCode.matches(CODE))
        assertTrue(alertCode.matches("135790"))
    }

    @Test
    fun `turning it off stops it matching`() {
        alertCode.set(CODE)
        alertCode.clear()

        assertFalse(alertCode.isSet())
        assertFalse(alertCode.matches(CODE))
    }

    @Test
    fun `the file holds neither the code nor its plain hash, and differs on every save`() {
        alertCode.set(CODE)
        val first = file.readBytes()
        alertCode.set(CODE)

        assertFalse(first.toString(Charsets.ISO_8859_1).contains(CODE))
        assertFalse(first.contentEquals(file.readBytes()))
    }

    @Test
    fun `a file under another device key, a corrupt file or junk never match`() {
        alertCode.set(CODE)
        val otherDevice = AlertCode(file, WrapKeyProvider { newKey() })
        assertFalse(otherDevice.matches(CODE))

        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertFalse(alertCode.matches(CODE))

        file.writeBytes(ByteArray(64).also(SecureRandom()::nextBytes))
        assertFalse(alertCode.matches(CODE))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a code must be six digits`() {
        alertCode.set("12345")
    }

    @Test
    fun `a failed save leaves the old code in place`() {
        alertCode.set(CODE)
        val before = file.readBytes()
        val broken = AlertCode(file, WrapKeyProvider { error("keystore down") })

        runCatching { broken.set("135790") }

        assertArrayEquals(before, file.readBytes())
        assertTrue(alertCode.matches(CODE))
    }

    private companion object {
        const val CODE = "246813"

        fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()

        val wrapKey = newKey()
        val wrapKeys = WrapKeyProvider { wrapKey }
    }
}
