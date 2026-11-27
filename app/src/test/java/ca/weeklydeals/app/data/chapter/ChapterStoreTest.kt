package ca.weeklydeals.app.data.chapter

import java.io.File
import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChapterStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `missing file reads as empty state`() {
        val file = File(tempFolder.root, ChapterStore.FILE_NAME)
        val store = ChapterStore(file, ByteArray(32) { it.toByte() })
        try {
            assertEquals(ChapterState(), store.read())
        } finally {
            store.close()
        }
    }

    @Test
    fun `round trips encrypted chapter state and does not store plaintext`() {
        val file = File(tempFolder.root, ChapterStore.FILE_NAME)
        val key = ByteArray(32) { (it * 7 + 3).toByte() }
        val expected = ChapterState(
            checkedIds = setOf("money_id", "money_sin", "children_pickup", "pets_vaccines"),
            savingsGoal = SavingsGoal(goalCents = 150000L, savedCents = 42550L),
            courtDates = listOf(CourtDateItem("c1", "2026-12-10", "KBPO review \"Room 3\"")),
            wellbeing = listOf(WellbeingCheckIn("2026-11-26", 4, "Slept better\ntoday")),
            personalGoals = listOf(PersonalGoal("g1", "Call Alberta Supports", true)),
            childSafeWord = "sunflower",
        )

        val writer = ChapterStore(file, key)
        writer.write(expected)
        writer.close()

        assertTrue(file.isFile)
        val raw = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(raw.contains("KBPO review"))
        assertFalse(raw.contains("money_id"))
        assertFalse(raw.contains("Alberta Supports"))
        assertFalse(raw.contains("sunflower"))

        val reader = ChapterStore(file, key)
        try {
            assertEquals(expected, reader.read())
        } finally {
            reader.close()
        }
    }

    @Test
    fun `wrong session key cannot decrypt chapter state`() {
        val file = File(tempFolder.root, ChapterStore.FILE_NAME)
        val keyA = ByteArray(32) { 1 }
        val keyB = ByteArray(32) { 2 }

        val writer = ChapterStore(file, keyA)
        writer.write(ChapterState(checkedIds = setOf("money_id")))
        writer.close()

        val wrongReader = ChapterStore(file, keyB)
        try {
            assertThrows(GeneralSecurityException::class.java) {
                wrongReader.read()
            }
        } finally {
            wrongReader.close()
        }
    }

    @Test
    fun `tampered ciphertext is rejected`() {
        val file = File(tempFolder.root, ChapterStore.FILE_NAME)
        val key = ByteArray(32) { 9 }
        val writer = ChapterStore(file, key)
        writer.write(ChapterState(checkedIds = setOf("money_id")))
        writer.close()

        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
        file.writeBytes(bytes)

        val reader = ChapterStore(file, key)
        try {
            assertThrows(GeneralSecurityException::class.java) {
                reader.read()
            }
        } finally {
            reader.close()
        }
    }

    @Test
    fun `closed store refuses read and write`() {
        val file = File(tempFolder.root, ChapterStore.FILE_NAME)
        val store = ChapterStore(file, ByteArray(32) { 5 })
        store.close()
        assertThrows(IllegalStateException::class.java) { store.read() }
        assertThrows(IllegalStateException::class.java) { store.write(ChapterState()) }
    }

    @Test
    fun `legacy json without childSafeWord decodes cleanly`() {
        val legacyJson = """{"v":1,"checked":["money_id"],"savings":{"goal":0,"saved":0},"courtDates":[],"wellbeing":[],"goals":[]}"""
        val decoded = ChapterStateJson.decode(legacyJson)
        assertEquals(setOf("money_id"), decoded.checkedIds)
        assertEquals("", decoded.childSafeWord)
    }
}
