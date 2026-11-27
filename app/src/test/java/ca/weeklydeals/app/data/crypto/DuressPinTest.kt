package ca.weeklydeals.app.data.crypto

import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuressPinTest {

    private val dir = Files.createTempDirectory("deals-duress").toFile()
    private val file = File(dir, DuressPin.FILE_NAME)
    private val duress = DuressPin(file, wrapKeys)

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `nothing matches before a PIN is set`() {
        assertFalse(duress.isSet())
        assertFalse(duress.matches(CODE))
    }

    @Test
    fun `the saved PIN matches and any other code does not`() {
        duress.set(CODE)

        assertTrue(duress.isSet())
        assertTrue(duress.matches(CODE))
        assertFalse(duress.matches("135792"))
        assertFalse(duress.matches(""))
    }

    @Test
    fun `changing the PIN replaces the old one`() {
        duress.set(CODE)
        duress.set("135790")

        assertFalse(duress.matches(CODE))
        assertTrue(duress.matches("135790"))
    }

    @Test
    fun `removing the PIN turns it off`() {
        duress.set(CODE)
        duress.clear()

        assertFalse(duress.isSet())
        assertFalse(duress.matches(CODE))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a PIN that is not six digits is refused`() {
        duress.set("12345")
    }

    @Test
    fun `the file never holds the PIN in plain text`() {
        duress.set(CODE)

        val text = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(CODE in text)
    }

    @Test
    fun `a corrupt file never throws and matches nothing`() {
        duress.set(CODE)
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertFalse(duress.matches(CODE))

        file.writeBytes(ByteArray(0))
        assertFalse(duress.matches(CODE))

        // Right header, garbage after it, including an absurd IV length.
        file.writeBytes("DEALSDUR".toByteArray() + byteArrayOf(1, 120) + ByteArray(10) { 7 })
        assertFalse(duress.matches(CODE))
    }

    @Test
    fun `a tampered ciphertext never throws and matches nothing`() {
        duress.set(CODE)
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes.last().toInt() xor 0x55).toByte()
        file.writeBytes(bytes)

        assertFalse(duress.matches(CODE))
    }

    @Test
    fun `a Keystore failure while reading never throws`() {
        duress.set(CODE)
        val broken = DuressPin(file, WrapKeyProvider { error("keystore down") })

        assertFalse(broken.matches(CODE))
    }

    @Test
    fun `a Keystore failure while saving leaves the old PIN working`() {
        duress.set(CODE)
        val before = file.readBytes()
        val broken = DuressPin(file, WrapKeyProvider { error("keystore down") })

        runCatching { broken.set("135790") }

        assertArrayEquals(before, file.readBytes())
        assertTrue(duress.matches(CODE))
    }

    // The decoy options, kept in their own wrapped file.

    private val configFile = File(dir, DuressConfigStore.FILE_NAME)
    private val config = DuressConfigStore(configFile, wrapKeys)

    @Test
    fun `options default to silent alert off and no names`() {
        assertEquals(DuressConfig(), config.read())
        assertFalse(config.read().silentAlert)
    }

    @Test
    fun `options round trip`() {
        config.write(DuressConfig(true, listOf("Mom", "Work"), listOf("Gift ideas", "Car maintenance", "Book list")))

        assertEquals(
            DuressConfig(true, listOf("Mom", "Work"), listOf("Gift ideas", "Car maintenance", "Book list")),
            config.read(),
        )
    }

    @Test
    fun `blank names are dropped and long or multi-line ones are tidied`() {
        config.write(DuressConfig(false, listOf("  ", "Sam\nWork", "x".repeat(100)), listOf("", "Book list")))

        val read = config.read()
        assertEquals(listOf("Sam Work", "x".repeat(DuressConfig.MAX_LENGTH)), read.contactNames)
        assertEquals(listOf("Book list"), read.noteTitles)
    }

    @Test
    fun `corrupt options read as the defaults and never throw`() {
        config.write(DuressConfig(true, listOf("Mom"), emptyList()))
        configFile.writeBytes(byteArrayOf(9, 9, 9))
        assertEquals(DuressConfig(), config.read())

        config.write(DuressConfig(true, listOf("Mom"), emptyList()))
        assertEquals(DuressConfig(), DuressConfigStore(configFile, WrapKeyProvider { error("keystore down") }).read())
    }

    private companion object {
        const val CODE = "246813"

        val wrapKey: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()
        val wrapKeys = WrapKeyProvider { wrapKey }
    }
}
