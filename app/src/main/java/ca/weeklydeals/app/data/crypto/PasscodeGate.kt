package ca.weeklydeals.app.data.crypto

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Outcome of typing into the cover app's search box. */
sealed interface GateResult {
    /** Not a passcode: run an ordinary deals search for [text]. */
    data class Search(val text: String) : GateResult

    /** A passcode-shaped entry that did not unlock; the cover shows an ordinary "no results". */
    data object Rejected : GateResult

    /**
     * The secret alert code (backlog 12.2): start an SOS without opening the real app. The cover
     * shows exactly what it shows for [Rejected].
     */
    data object Alert : GateResult

    /**
     * The duress PIN (story 92): open the hidden app in decoy mode, which looks exactly like a real
     * unlock. [silentAlert] asks the caller to also start the alert-code SOS quietly.
     */
    data class Duress(val silentAlert: Boolean) : GateResult

    /** The PIN opened [KeyManager]'s wrap; [key] is the 32-byte SQLCipher key, owned by the caller. */
    class Unlocked(val key: ByteArray) : GateResult {
        override fun equals(other: Any?): Boolean =
            other is Unlocked && key.contentEquals(other.key)

        override fun hashCode(): Int = key.contentHashCode()

        override fun toString(): String = "Unlocked(key=<redacted>)"
    }
}

/**
 * The hidden entry point of design doc 3.3.4: a `#` followed by six digits typed into the cover
 * app's search box is tried as the PIN; anything else is an ordinary search.
 *
 * The gate exists to make brute force expensive without revealing that a safety app is
 * installed. A wrong code is indistinguishable from an ordinary bad promo code to anyone
 * watching: there is no error message, only a search with no results, and during a lockout the
 * cover simply keeps showing its normal search UI while [submit] is suspended.
 *
 * Lockout policy: failures 1–3 cost nothing; the n-th consecutive failure (n >= 4) waits
 * [lockoutDelayMillis] = `min(30 s shl (n - 4), 15 min)`. While a lockout is in force, further
 * codes wait out the remainder and are rejected without being evaluated. State is persisted
 * before any wait, so killing the process during a delay does not reset it.
 *
 * `gate_state.bin` layout (big-endian, written with [DataOutputStream]):
 * ```
 * "DEALSGST" (8 ASCII bytes) | version u8 = 1 | failures i32 | blockedUntil i64 (UTC epoch ms)
 * ```
 * A missing or corrupt file means zero failures and no lockout.
 *
 * Every rejected code, including one typed during a lockout, also queues its time (never the
 * text) in [attempts]; `AppContainer.unlock` moves the queue into the login history (#17).
 * An ordinary search, or a code typed before any PIN exists, is not an attempt.
 *
 * The secret alert code ([alertCode], backlog 12.1-12.2) is checked first, before any lockout,
 * so an SOS is never delayed. It returns [GateResult.Alert], is not an attempt, resets nothing
 * and is not logged; the cover shows it like a rejected code.
 */
class PasscodeGate(
    private val keyManager: KeyManager,
    private val stateFile: File = keyManager.gateFile.resolveSibling(STATE_FILE_NAME),
    private val clock: () -> Long = System::currentTimeMillis,
    private val wait: suspend (Long) -> Unit = { delay(it) },
    private val attempts: PendingAttempts =
        PendingAttempts(keyManager.gateFile.resolveSibling(PendingAttempts.FILE_NAME), keyManager.wrapKeys),
    private val alertCode: AlertCode? = null,
    private val duressPin: DuressPin? = null,
    private val duressConfig: DuressConfigStore? = null,
) {

    private val mutex = Mutex()

    /** Evaluates one search-box entry. Safe to call concurrently; calls are serialised. */
    suspend fun submit(input: String): GateResult {
        val trimmed = input.trim()
        if (!CODE.matches(trimmed)) return GateResult.Search(trimmed)
        val pin = trimmed.substring(1)

        if (alertCode != null && withContext(Dispatchers.IO) { alertCode.matches(pin) }) return GateResult.Alert
        if (duressPin != null && withContext(Dispatchers.IO) { duressPin.matches(pin) }) {
            // A real unlock pays for one PBKDF2 derivation; pay the same so the timing cannot tell.
            // The duress PIN never opens the wrap, so this only burns time. It is not an attempt: no
            // counter moves and no history is written, so nothing differs from a quiet success.
            withContext(Dispatchers.Default) { keyManager.unlock(pin)?.fill(0) }
            val silent = withContext(Dispatchers.IO) { duressConfig?.read()?.silentAlert == true }
            return GateResult.Duress(silent)
        }
        return mutex.withLock {
            attempt { keyManager.unlock(pin) }?.let(GateResult::Unlocked) ?: GateResult.Rejected
        }
    }

    /** Confirms a destructive action with the same attempt limits as unlocking. */
    suspend fun verifyPin(pin: String): Boolean {
        if (!CODE.matches("#$pin")) return false
        return mutex.withLock {
            attempt {
                keyManager.unlock(pin)?.let { key ->
                    key.fill(0)
                    true
                }
            } == true
        }
    }

    /**
     * Change Passcode (#42): stores the same database key under [newPin] when [currentPin] is
     * right (design doc 3.3.4). A wrong [currentPin] is a failed attempt like a wrong code in the
     * search box: it is counted, queued for the login history and adds the same delay, so the
     * change screen is no faster way to guess. Both PINs must be six digits.
     *
     * Returns false for a wrong [currentPin] or during a lockout. Throws if the Keystore or the
     * file system fails; the old PIN then still works.
     */
    suspend fun changePin(currentPin: String, newPin: String): Boolean {
        require(CODE.matches("#$currentPin") && CODE.matches("#$newPin")) { "A PIN is six digits" }
        return mutex.withLock {
            attempt { if (keyManager.rewrap(currentPin, newPin)) Unit else null } != null
        }
    }

    /**
     * Forgotten PIN (#42): runs [erase], then stores a brand-new database key under [newPin] and
     * clears the lockout. The old key cannot be recovered without the old PIN, so whatever it
     * protected must be erased first; [erase] runs before the new key exists, so a crash between
     * the two leaves the old PIN opening an empty store rather than a store no PIN can open.
     * Queued attempt times are kept for the new login history.
     *
     * The caller must have verified the account first. Blocking work runs off the main thread.
     */
    suspend fun reset(newPin: String, erase: () -> Unit) {
        require(CODE.matches("#$newPin")) { "A PIN is six digits" }
        mutex.withLock {
            withContext(Dispatchers.IO) { erase() }
            withContext(Dispatchers.Default) { keyManager.setUp(newPin) }
            withContext(Dispatchers.IO) { writeState(GateState.CLEAR) }
        }
    }

    /**
     * One PIN check under the lockout policy: returns what [check] returns, or null when the PIN
     * was wrong, a lockout was in force or no PIN exists. [check] returns null for a wrong PIN.
     * Call with [mutex] held.
     */
    private suspend fun <T : Any> attempt(check: () -> T?): T? {
        val state = withContext(Dispatchers.IO) { readState() }

        // A clock moved backwards must not stretch the lockout past the policy maximum.
        val remaining = (state.blockedUntil - clock()).coerceAtMost(MAX_DELAY_MS)
        if (remaining > 0) {
            withContext(Dispatchers.IO) { attempts.add(clock()) }
            wait(remaining)
            return null
        }

        // No account yet: every code is simply wrong, and there is nothing to brute-force.
        if (!keyManager.isSetUp()) return null

        val result = withContext(Dispatchers.Default) { check() }
        if (result != null) {
            if (state != GateState.CLEAR) withContext(Dispatchers.IO) { writeState(GateState.CLEAR) }
            return result
        }

        val failures = if (state.failures == Int.MAX_VALUE) Int.MAX_VALUE else state.failures + 1
        val delayMs = lockoutDelayMillis(failures)
        val now = clock()
        val blockedUntil = if (delayMs > 0) now + delayMs else 0L
        withContext(Dispatchers.IO) {
            writeState(GateState(failures, blockedUntil))
            attempts.add(now)
        }
        if (delayMs > 0) wait(delayMs)
        return null
    }

    private fun readState(): GateState {
        val bytes = try {
            if (!stateFile.isFile) return GateState.CLEAR
            stateFile.readBytes()
        } catch (e: IOException) {
            return GateState.CLEAR
        }
        return try {
            DataInputStream(bytes.inputStream()).use { input ->
                val magic = ByteArray(STATE_MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(STATE_MAGIC)) return GateState.CLEAR
                if (input.readUnsignedByte() != STATE_VERSION) return GateState.CLEAR
                val failures = input.readInt()
                val blockedUntil = input.readLong()
                if (failures < 0 || blockedUntil < 0 || input.available() != 0) return GateState.CLEAR
                GateState(failures, blockedUntil)
            }
        } catch (e: IOException) {
            GateState.CLEAR
        }
    }

    /**
     * Best effort: if storage fails the in-process wait still applies, and crashing the cover app
     * over a lockout file would be far more conspicuous than losing one persisted count.
     */
    private fun writeState(state: GateState) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(STATE_MAGIC)
            out.writeByte(STATE_VERSION)
            out.writeInt(state.failures)
            out.writeLong(state.blockedUntil)
        }
        try {
            writeAtomically(stateFile, bytes.toByteArray())
        } catch (e: IOException) {
            // Nothing to log: the cover app must not leave traces of the gate in Logcat.
        }
    }

    private data class GateState(val failures: Int, val blockedUntil: Long) {
        companion object {
            val CLEAR = GateState(failures = 0, blockedUntil = 0L)
        }
    }

    companion object {
        /** A passcode attempt: `#` and exactly six digits. */
        val CODE = Regex("^#[0-9]{6}$")

        const val STATE_FILE_NAME = "gate_state.bin"

        /** Failures that cost nothing before the lockout starts. */
        const val FREE_FAILURES = 3
        const val BASE_DELAY_MS = 30_000L
        const val MAX_DELAY_MS = 15 * 60_000L

        private const val STATE_VERSION = 1
        private val STATE_MAGIC = "DEALSGST".toByteArray(Charsets.US_ASCII)

        /** Delay after the [failures]-th consecutive failure: 0, 0, 0, 30 s, 60 s, 120 s, … 15 min. */
        fun lockoutDelayMillis(failures: Int): Long {
            if (failures <= FREE_FAILURES) return 0L
            val shift = failures - FREE_FAILURES - 1
            // 30 s shl 5 already exceeds the cap; also avoids Long shift wrap-around.
            return if (shift >= 5) MAX_DELAY_MS else minOf(BASE_DELAY_MS shl shift, MAX_DELAY_MS)
        }
    }
}
