package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.entity.NoteEntity
import org.junit.Assert.*
import org.junit.Test

class JournalBackupTest {
    @Test fun authenticatedBackupPreservesTextAndDropsSharing() {
        val secret = "sample passphrase".toCharArray()
        val row = NoteEntity("record1",title = "Example",body = "Line one\nLine two",createdAt = 1,updatedAt = 3,shared = true)
        val bytes = JournalBackup.encode(listOf(row), secret)
        assertFalse(String(bytes).contains(row.body))
        assertEquals(listOf(row.copy(shared = false)), JournalBackup.decode(bytes, secret))
        assertTrue(runCatching { JournalBackup.decode(bytes,"different passphrase".toCharArray()) }.isFailure)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertTrue(runCatching { JournalBackup.decode(bytes,secret) }.isFailure)
    }
}
