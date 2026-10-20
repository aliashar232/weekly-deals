package ca.weeklydeals.app.data.crypto

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinOwnerTest {

    private val dir = Files.createTempDirectory("deals-pin-owner").toFile()
    private val file = File(dir, PinOwner.FILE_NAME)
    private val owner = PinOwner(file)

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `the recorded account is the owner and another account is not`() {
        owner.record("survivor-uid")

        assertTrue(owner.isOwner("survivor-uid"))
        assertFalse(owner.isOwner("other-uid"))
    }

    @Test
    fun `recording again replaces the owner`() {
        owner.record("survivor-uid")
        owner.record("new-uid")

        assertFalse(owner.isOwner("survivor-uid"))
        assertTrue(owner.isOwner("new-uid"))
    }

    @Test
    fun `no file means nobody is the owner`() {
        assertFalse(owner.isOwner("survivor-uid"))
    }

    @Test
    fun `a corrupt file means nobody is the owner`() {
        owner.record("survivor-uid")
        val bytes = file.readBytes()
        file.writeBytes(bytes.copyOf(bytes.size - 1))

        assertFalse(owner.isOwner("survivor-uid"))
    }

    @Test
    fun `the file does not contain the account id`() {
        owner.record("survivor-uid")

        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains("survivor-uid"))
    }
}
