package ca.weeklydeals.app.data.crypto

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PasscodeGateTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var dir: File
    private lateinit var gateFile: File
    private lateinit var stateFile: File
    private lateinit var attempts: PendingAttempts
    private lateinit var keyManager: KeyManager
    private lateinit var gate: PasscodeGate

    /** Injected clock: tests move it forward by hand. */
    private var now = 1_000_000L

    /** Every delay the gate asked for, in order. Nothing actually sleeps. */
    private val waits = mutableListOf<Long>()

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("deals-gate").toFile()
        gateFile = File(dir, KeyManager.GATE_FILE_NAME)
        stateFile = File(dir, PasscodeGate.STATE_FILE_NAME)
        keyManager = KeyManager(context, gateFile, wrapKeys)
        attempts = PendingAttempts(File(dir, PendingAttempts.FILE_NAME), wrapKeys)
        gate = PasscodeGate(keyManager, clock = { now }, wait = { ms -> waits += ms }, attempts = attempts)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    /**
     * PBKDF2 at 600 000 iterations takes seconds on the JVM, so setUp(PIN) runs once per test
     * class: the first caller stores the resulting gate.bin and later tests copy it in.
     */
    private fun setUpPin() {
        val stored = template
        if (stored == null) {
            keyManager.setUp(PIN)
            template = gateFile.readBytes()
        } else {
            gateFile.writeBytes(stored)
        }
    }

    private suspend fun failTimes(count: Int) {
        repeat(count) { assertEquals(GateResult.Rejected, gate.submit(WRONG_CODE)) }
    }

    @Test
    fun `CODE accepts a hash and exactly six digits`() {
        assertTrue(PasscodeGate.CODE.matches("#482913"))
        assertFalse(PasscodeGate.CODE.matches("#48291"))
        assertFalse(PasscodeGate.CODE.matches("#4829134"))
        assertFalse(PasscodeGate.CODE.matches("482913"))
    }

    @Test
    fun `non-code input is a search and is not counted as an attempt`() = runTest {
        setUpPin()

        assertEquals(GateResult.Search("milk"), gate.submit("milk"))
        assertEquals(GateResult.Search("123456"), gate.submit("123456"))

        assertFalse(stateFile.exists())
        assertTrue(waits.isEmpty())
        assertEquals(emptyList<Long>(), attempts.read())
    }

    @Test
    fun `a code is rejected and nothing is recorded when no pin is set up`() = runTest {
        assertEquals(GateResult.Rejected, gate.submit(CODE))

        assertFalse(stateFile.exists())
        assertTrue(waits.isEmpty())
        assertEquals(emptyList<Long>(), attempts.read())
    }

    @Test
    fun `each wrong code queues its time for the login history`() = runTest(timeout = TIMEOUT) {
        setUpPin()

        failTimes(1)
        now += 5_000L
        failTimes(1)

        assertEquals(listOf(1_000_000L, 1_005_000L), attempts.read())
    }

    @Test
    fun `a code typed during a lockout is queued as a failed attempt`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        failTimes(4)

        now += 10_000L
        assertEquals(GateResult.Rejected, gate.submit(CODE))

        assertEquals(List(4) { 1_000_000L } + 1_010_000L, attempts.read())
    }

    @Test
    fun `the right code queues nothing`() = runTest(timeout = TIMEOUT) {
        setUpPin()

        assertTrue(gate.submit(CODE) is GateResult.Unlocked)

        assertEquals(emptyList<Long>(), attempts.read())
    }

    @Test
    fun `the right code unlocks with the 32-byte database key`() = runTest(timeout = TIMEOUT) {
        setUpPin()

        val result = gate.submit(CODE)

        assertTrue(result is GateResult.Unlocked)
        val key = (result as GateResult.Unlocked).key
        assertEquals(KeyManager.KEY_BYTES, key.size)
        assertArrayEquals(keyManager.unlock(PIN), key)
    }

    @Test
    fun `the fourth consecutive failure waits 30 seconds`() = runTest(timeout = TIMEOUT) {
        setUpPin()

        failTimes(PasscodeGate.FREE_FAILURES)
        assertEquals(0L, PasscodeGate.lockoutDelayMillis(1))
        assertEquals(0L, PasscodeGate.lockoutDelayMillis(3))
        assertTrue(waits.isEmpty())

        failTimes(1)

        assertEquals(listOf(PasscodeGate.lockoutDelayMillis(4)), waits)
        assertEquals(30_000L, waits.last())
        assertTrue(waits.last() >= 30_000L)
    }

    @Test
    fun `the fifth and sixth failures wait 60 and 120 seconds`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        failTimes(4)

        now += 30_000L
        failTimes(1)
        assertEquals(PasscodeGate.lockoutDelayMillis(5), waits.last())
        assertEquals(60_000L, waits.last())

        now += 60_000L
        failTimes(1)
        assertEquals(PasscodeGate.lockoutDelayMillis(6), waits.last())
        assertEquals(120_000L, waits.last())
    }

    @Test
    fun `a successful unlock clears the failure count`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        failTimes(4)

        now += 30_000L
        assertTrue(gate.submit(CODE) is GateResult.Unlocked)

        now += 1_000L
        failTimes(1)

        // Without the reset this would be failure 5 and wait 60 s.
        assertEquals(listOf(30_000L), waits)
    }

    @Test
    fun `during a lockout even the right code is rejected without evaluation`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        failTimes(4)

        assertEquals(GateResult.Rejected, gate.submit(CODE))
        assertEquals(listOf(30_000L, 30_000L), waits)

        now += 30_000L
        assertTrue(gate.submit(CODE) is GateResult.Unlocked)
    }

    @Test
    fun `changePin keeps the database key and only the new code unlocks`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        val before = (gate.submit(CODE) as GateResult.Unlocked).key

        assertTrue(gate.changePin(PIN, NEW_PIN))

        assertEquals(GateResult.Rejected, gate.submit(CODE))
        val after = gate.submit(NEW_CODE)
        assertTrue(after is GateResult.Unlocked)
        assertArrayEquals(before, (after as GateResult.Unlocked).key)
    }

    @Test
    fun `a wrong current pin is a failed attempt and changes nothing`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        failTimes(3)
        now += 1_000L

        assertFalse(gate.changePin("000000", NEW_PIN))

        // The fourth failure overall, so the lockout starts as it would in the search box.
        assertEquals(listOf(PasscodeGate.BASE_DELAY_MS), waits)
        assertEquals(List(3) { 1_000_000L } + 1_001_000L, attempts.read())
        now += PasscodeGate.BASE_DELAY_MS
        assertTrue(gate.submit(CODE) is GateResult.Unlocked)
    }

    @Test
    fun `during a lockout changePin is refused without evaluation`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        failTimes(4)
        val gateBytes = gateFile.readBytes()

        assertFalse(gate.changePin(PIN, NEW_PIN))

        assertArrayEquals(gateBytes, gateFile.readBytes())
    }

    @Test
    fun `destructive confirmation shares unlock failure limits and cannot bypass an active lockout`() = runTest {
        val manager = mockk<KeyManager>()
        every { manager.isSetUp() } returns true
        every { manager.unlock("000000") } returns null
        val recoveredKey = ByteArray(KeyManager.KEY_BYTES) { 7 }
        every { manager.unlock(PIN) } returns recoveredKey
        val confirmationGate = PasscodeGate(manager, stateFile, clock = { now }, wait = { waits += it }, attempts = attempts)

        repeat(3) { assertEquals(GateResult.Rejected, confirmationGate.submit(WRONG_CODE)) }
        assertFalse(confirmationGate.verifyPin("000000"))
        assertEquals(listOf(PasscodeGate.BASE_DELAY_MS), waits)
        assertEquals(List(4) { now }, attempts.read())

        assertFalse(confirmationGate.verifyPin(PIN))
        verify(exactly = 0) { manager.unlock(PIN) }
        assertEquals(listOf(PasscodeGate.BASE_DELAY_MS, PasscodeGate.BASE_DELAY_MS), waits)

        now += PasscodeGate.BASE_DELAY_MS
        assertTrue(confirmationGate.verifyPin(PIN))
        assertArrayEquals(ByteArray(KeyManager.KEY_BYTES), recoveredKey)
        verify(exactly = 1) { manager.unlock(PIN) }
        // Confirmation succeeded and cleared prior failures. The next wrong PIN is free again.
        assertFalse(confirmationGate.verifyPin("000000"))
        assertEquals(2, waits.size)
    }

    @Test
    fun `destructive confirmation rejects malformed PINs before touching key material`() = runTest {
        val manager = mockk<KeyManager>(relaxed = true)
        val confirmationGate = PasscodeGate(manager, stateFile, clock = { now }, wait = { waits += it }, attempts = attempts)

        listOf("12345", "1234567", "12a456", "#482913", "").forEach { assertFalse(confirmationGate.verifyPin(it)) }

        verify(exactly = 0) { manager.unlock(any()) }
        assertTrue(attempts.read().isEmpty())
        assertFalse(stateFile.exists())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `changePin rejects a new pin that is not six digits`() = runTest {
        gate.changePin(PIN, "12345")
    }

    @Test
    fun `reset erases first, then sets a fresh key and clears the lockout`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        val oldKey = (gate.submit(CODE) as GateResult.Unlocked).key
        failTimes(4)
        var gateAtErase: ByteArray? = null

        gate.reset(NEW_PIN) { gateAtErase = gateFile.readBytes() }

        // The old wrap was still in place while erasing: the new key did not exist yet.
        assertArrayEquals(template, gateAtErase)
        waits.clear()
        assertEquals(GateResult.Rejected, gate.submit(CODE))
        val unlocked = gate.submit(NEW_CODE)
        assertTrue(unlocked is GateResult.Unlocked)
        assertFalse(oldKey.contentEquals((unlocked as GateResult.Unlocked).key))
        assertTrue(waits.isEmpty())
        // Wrong codes from before the reset still reach the next login history.
        assertEquals(5, attempts.read().size)
    }

    @Test
    fun `reset with no pin yet sets the first one`() = runTest(timeout = TIMEOUT) {
        var erased = false

        gate.reset(NEW_PIN) { erased = true }

        assertTrue(erased)
        assertTrue(gate.submit(NEW_CODE) is GateResult.Unlocked)
    }

    private fun gateWithAlertCode(): PasscodeGate {
        val alertCode = AlertCode(File(dir, AlertCode.FILE_NAME), wrapKeys).apply { set(ALERT_PIN) }
        return PasscodeGate(keyManager, clock = { now }, wait = { ms -> waits += ms }, attempts = attempts, alertCode = alertCode)
    }

    @Test
    fun `the alert code returns Alert and is not an attempt`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        val alertGate = gateWithAlertCode()

        assertEquals(GateResult.Alert, alertGate.submit("#$ALERT_PIN"))

        assertFalse(stateFile.exists())
        assertEquals(emptyList<Long>(), attempts.read())
        assertTrue(waits.isEmpty())
        // The PIN still unlocks, and other codes are still wrong.
        assertTrue(alertGate.submit(CODE) is GateResult.Unlocked)
        assertEquals(GateResult.Rejected, alertGate.submit(WRONG_CODE))
    }

    @Test
    fun `the alert code works at once during a lockout and leaves the lockout as it was`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        val alertGate = gateWithAlertCode()
        repeat(4) { assertEquals(GateResult.Rejected, alertGate.submit(WRONG_CODE)) }
        val lockout = stateFile.readBytes()
        waits.clear()

        assertEquals(GateResult.Alert, alertGate.submit("#$ALERT_PIN"))

        assertTrue(waits.isEmpty())
        assertArrayEquals(lockout, stateFile.readBytes())
        assertEquals(4, attempts.read().size)
    }

    @Test
    fun `the alert code works even before a PIN exists, and searches stay searches`() = runTest {
        val alertGate = gateWithAlertCode()

        assertEquals(GateResult.Alert, alertGate.submit("  #$ALERT_PIN "))
        assertEquals(GateResult.Search(ALERT_PIN), alertGate.submit(ALERT_PIN))
    }

    companion object {
        private const val PIN = "482913"
        private const val ALERT_PIN = "246813"
        private const val CODE = "#$PIN"
        private const val WRONG_CODE = "#000000"
        private const val NEW_PIN = "715264"
        private const val NEW_CODE = "#$NEW_PIN"

        /** Several real PBKDF2 derivations per test; leave room above runTest's 60 s default. */
        private val TIMEOUT = 5.minutes

        /** Stable software stand-in for the AndroidKeyStore wrap key, shared with [template]. */
        private val wrapKey: SecretKey = KeyGenerator.getInstance("AES")
            .apply { init(256, SecureRandom()) }
            .generateKey()
        private val wrapKeys = WrapKeyProvider { wrapKey }

        /** gate.bin bytes from the single setUp(PIN) of this class. */
        private var template: ByteArray? = null
    }

    // ── Backlog #5 (design doc 3.3.4): docs only after unlock; only the time is buffered ──────

    /**
     * The typed passcode text must never be stored in [PendingAttempts.FILE_NAME].
     * Only the UTC epoch time (8 bytes, big-endian, AES-GCM encrypted) is kept.
     */
    @Test
    fun `the typed code text is never written to the attempts file`() = runTest(timeout = TIMEOUT) {
        setUpPin()

        gate.submit(WRONG_CODE)

        val attemptsBytes = File(dir, PendingAttempts.FILE_NAME).readBytes()
        val wrongText = WRONG_CODE.toByteArray(Charsets.US_ASCII)
        // The PIN digits ("#000000") must not appear as a contiguous run anywhere in the file.
        assertFalse(
            "PIN text found in gate_attempts.bin",
            attemptsBytes.asList().windowed(wrongText.size).any { it == wrongText.asList() },
        )
        // Sanity: the file does exist (one timestamp was buffered).
        assertTrue(File(dir, PendingAttempts.FILE_NAME).isFile)
    }

    /**
     * A successful unlock must NOT clear [PendingAttempts]. AppContainer moves them into the
     * login history on the next DB open (#17), so clearing here would lose the buffered times.
     */
    @Test
    fun `a successful unlock preserves pending failure times for AppContainer to flush`() = runTest(timeout = TIMEOUT) {
        setUpPin()
        failTimes(2)
        val buffered = attempts.read()
        assertEquals(2, buffered.size)

        val result = gate.submit(CODE)

        assertTrue(result is GateResult.Unlocked)
        // Times still present — AppContainer flushes them after opening the DB.
        assertEquals(buffered, attempts.read())
    }
}
