package ca.weeklydeals.app.data.crypto

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** How `#` + digits are routed on the cover once a duress PIN exists (story 92). */
@RunWith(RobolectricTestRunner::class)
class DuressGateTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var dir: File
    private lateinit var stateFile: File
    private lateinit var attempts: PendingAttempts
    private lateinit var keyManager: KeyManager
    private lateinit var duressPin: DuressPin
    private lateinit var duressConfig: DuressConfigStore
    private lateinit var gate: PasscodeGate
    private val waits = mutableListOf<Long>()
    private var now = 1_000_000L

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("deals-duress-gate").toFile()
        val gateFile = File(dir, KeyManager.GATE_FILE_NAME)
        stateFile = File(dir, PasscodeGate.STATE_FILE_NAME)
        keyManager = KeyManager(context, gateFile, wrapKeys)
        attempts = PendingAttempts(File(dir, PendingAttempts.FILE_NAME), wrapKeys)
        duressPin = DuressPin(File(dir, DuressPin.FILE_NAME), wrapKeys)
        duressConfig = DuressConfigStore(File(dir, DuressConfigStore.FILE_NAME), wrapKeys)
        val alert = AlertCode(File(dir, AlertCode.FILE_NAME), wrapKeys).apply { set(ALERT_PIN) }
        // PBKDF2 at 600 000 iterations is slow, so the PIN is set up once and copied in.
        template?.let(gateFile::writeBytes) ?: run {
            keyManager.setUp(PIN)
            template = gateFile.readBytes()
        }
        gate = PasscodeGate(
            keyManager, clock = { now }, wait = { waits += it }, attempts = attempts,
            alertCode = alert, duressPin = duressPin, duressConfig = duressConfig,
        )
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `real PIN opens the real space, duress PIN the decoy, alert code an SOS, anything else is generic`() =
        runTest(timeout = TIMEOUT) {
            duressPin.set(DURESS_PIN)

            assertTrue(gate.submit("#$PIN") is GateResult.Unlocked)
            assertEquals(GateResult.Duress(silentAlert = false), gate.submit("#$DURESS_PIN"))
            assertEquals(GateResult.Alert, gate.submit("#$ALERT_PIN"))
            assertEquals(GateResult.Rejected, gate.submit("#000000"))
            assertEquals(GateResult.Search("milk"), gate.submit("milk"))
            assertEquals(GateResult.Search(DURESS_PIN), gate.submit(DURESS_PIN))
        }

    @Test
    fun `the duress PIN never opens the real key`() = runTest(timeout = TIMEOUT) {
        duressPin.set(DURESS_PIN)

        val result = gate.submit("#$DURESS_PIN")

        assertFalse(result is GateResult.Unlocked)
        assertTrue(result is GateResult.Duress)
    }

    @Test
    fun `the silent alert flag follows the saved option`() = runTest(timeout = TIMEOUT) {
        duressPin.set(DURESS_PIN)
        assertEquals(GateResult.Duress(false), gate.submit("#$DURESS_PIN"))

        duressConfig.write(DuressConfig(silentAlert = true))
        assertEquals(GateResult.Duress(true), gate.submit("#$DURESS_PIN"))
    }

    @Test
    fun `using the duress PIN is not an attempt and moves no counter`() = runTest(timeout = TIMEOUT) {
        duressPin.set(DURESS_PIN)

        gate.submit("#$DURESS_PIN")

        assertFalse(stateFile.exists())
        assertEquals(emptyList<Long>(), attempts.read())
        assertTrue(waits.isEmpty())
    }

    @Test
    fun `a wrong code before and after the duress PIN counts exactly as it would without it`() = runTest(timeout = TIMEOUT) {
        duressPin.set(DURESS_PIN)
        gate.submit("#000000")
        gate.submit("#$DURESS_PIN")
        gate.submit("#000001")

        assertEquals(2, attempts.read().size)
    }

    @Test
    fun `the duress PIN works during a lockout and leaves it as it was`() = runTest(timeout = TIMEOUT) {
        duressPin.set(DURESS_PIN)
        repeat(4) { gate.submit("#000000") }
        val lockout = stateFile.readBytes()
        waits.clear()

        assertTrue(gate.submit("#$DURESS_PIN") is GateResult.Duress)

        assertTrue(waits.isEmpty())
        assertTrue(lockout.contentEquals(stateFile.readBytes()))
    }

    @Test
    fun `without a duress PIN that code is just a wrong code`() = runTest(timeout = TIMEOUT) {
        assertEquals(GateResult.Rejected, gate.submit("#$DURESS_PIN"))
    }

    @Test
    fun `after removal the old duress PIN is a wrong code again`() = runTest(timeout = TIMEOUT) {
        duressPin.set(DURESS_PIN)
        duressPin.clear()

        assertEquals(GateResult.Rejected, gate.submit("#$DURESS_PIN"))
    }

    @Test
    fun `a corrupt duress file never throws and is just a wrong code`() = runTest(timeout = TIMEOUT) {
        duressPin.set(DURESS_PIN)
        File(dir, DuressPin.FILE_NAME).writeBytes(byteArrayOf(1, 2, 3))
        File(dir, DuressConfigStore.FILE_NAME).writeBytes(byteArrayOf(4, 5))

        assertEquals(GateResult.Rejected, gate.submit("#$DURESS_PIN"))
        assertTrue(gate.submit("#$PIN") is GateResult.Unlocked)
    }

    companion object {
        private const val PIN = "482913"
        private const val ALERT_PIN = "246813"
        private const val DURESS_PIN = "135790"
        private val TIMEOUT = 5.minutes

        private val wrapKey: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()
        private val wrapKeys = WrapKeyProvider { wrapKey }
        private var template: ByteArray? = null
    }
}
