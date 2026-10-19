package ca.weeklydeals.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.crypto.GateResult
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.crypto.PendingAttempts
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.repository.UnlockHistoryRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Task 17.1 on a real device: wrong codes are queued under the real AndroidKeyStore key, and the
 * next unlock moves them and the unlock itself into the login history, the way
 * `AppContainer.unlock` does. Only times and success flags are kept, never the typed codes.
 */
@RunWith(AndroidJUnit4::class)
class LoginHistoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "login-history-" + UUID.randomUUID()).apply { mkdirs() }
    private val db = Room.inMemoryDatabaseBuilder(context, DealsDatabase::class.java).build()

    @After fun cleanUp() {
        db.close()
        dir.deleteRecursively()
    }

    @Test fun wrongCodesAndTheUnlockReachTheHistory() = runBlocking {
        val keyManager = KeyManager(context, gateFile = File(dir, KeyManager.GATE_FILE_NAME))
        keyManager.setUp("482913")
        var now = 1_000L
        val gate = PasscodeGate(keyManager, clock = { now }, wait = {})
        val pending = PendingAttempts(File(dir, PendingAttempts.FILE_NAME), keyManager.wrapKeys)

        assertEquals(GateResult.Rejected, gate.submit("#000000"))
        now = 2_000L
        assertEquals(GateResult.Rejected, gate.submit("#135790"))
        assertEquals(listOf(1_000L, 2_000L), pending.read())
        val stored = File(dir, PendingAttempts.FILE_NAME).readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(stored.contains("135790"))

        now = 3_000L
        assertTrue(gate.submit("#482913") is GateResult.Unlocked)
        val history = UnlockHistoryRepository(db.unlockAttemptDao) { now }
        history.recordUnlock(failedAt = pending.read())
        pending.clear()

        val rows = history.observeRecent().first()
        assertEquals(listOf(3_000L to true, 2_000L to false, 1_000L to false), rows.map { it.at to it.success })
        assertEquals(emptyList<Long>(), pending.read())
    }
}
