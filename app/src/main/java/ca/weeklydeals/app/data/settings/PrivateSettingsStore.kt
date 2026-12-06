package ca.weeklydeals.app.data.settings

import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.crypto.writeAtomically
import ca.weeklydeals.app.data.location.LocationAudience
import ca.weeklydeals.app.data.satellite.CompactSos
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class HiddenAppLanguage(val languageTag: String) {
    DEVICE(""), ENGLISH("en"), SPANISH("es");

    companion object {
        fun fromTag(tag: String): HiddenAppLanguage = entries.firstOrNull { it.languageTag == tag } ?: DEVICE
    }
}

/** Only the real app follows this; the cover stays light (design doc 3.3.7). */
enum class HiddenAppTheme(val tag: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    fun isDark(phoneIsDark: Boolean): Boolean = when (this) {
        SYSTEM -> phoneIsDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromTag(tag: String): HiddenAppTheme = entries.firstOrNull { it.tag == tag } ?: SYSTEM
    }
}

data class PrivateSettingsState(
    val language: HiddenAppLanguage = HiddenAppLanguage.DEVICE,
    val triggerPhrase: String = "",
    val theme: HiddenAppTheme = HiddenAppTheme.SYSTEM,
    /** The compact satellite SOS message (47.3); empty means [CompactSos.DEFAULT_MESSAGE]. */
    val sosMessage: String = "",
    /** Who live location sharing goes to (#57); nobody by default. */
    val locationAudience: LocationAudience = LocationAudience(),
    val dashboardShortcuts: List<String> = emptyList(),
    /** #123: a firm shake in the unlocked hidden app starts a private voice note. Off by default. */
    val shakeVoiceNote: Boolean = false,
    val fullHome: Boolean = false,
    val warningDismissed: Boolean = false,
    val betaAccepted: Boolean = false,
    val guideProgress: String = "",
    val lastIntakeId: String = "",
)

/**
 * Device-only preferences, encrypted under a device-bound Android Keystore key. Unlike the
 * PIN-protected database they can be read while the app is locked, which the voice trigger and
 * an SOS from the cover (alert code, sound countdown) need.
 */
class PrivateSettingsStore(private val file: File, private val wrapKeys: WrapKeyProvider) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(PrivateSettingsState())
    val state: StateFlow<PrivateSettingsState> = mutableState.asStateFlow()

    suspend fun load() = mutex.withLock {
        withContext(Dispatchers.IO) { mutableState.value = read() }
    }

    suspend fun setDashboardShortcuts(items: List<String>) {
        require(items.size in listOf(0, 3) && items.distinct().size == items.size && items.all { it.matches(Regex("[A-Za-z]{1,32}")) })
        update { copy(dashboardShortcuts = items.toList()) }
    }

    suspend fun setFullHome(value: Boolean) = update { copy(fullHome = value) }
    suspend fun dismissWarning() = update { copy(warningDismissed = true) }
    suspend fun acceptBeta() = update { copy(betaAccepted = true) }
    suspend fun setGuideProgress(value: String) = update { copy(guideProgress = value) }
    suspend fun setLastIntake(id: String) = update { copy(lastIntakeId = id) }

    suspend fun setLanguage(language: HiddenAppLanguage) = update { copy(language = language) }

    suspend fun setTheme(theme: HiddenAppTheme) = update { copy(theme = theme) }

    suspend fun setShakeVoiceNote(enabled: Boolean) = update { copy(shakeVoiceNote = enabled) }

    suspend fun setTriggerPhrase(phrase: String) {
        val normal = normaliseTriggerPhrase(phrase)
        require(isValidTriggerPhrase(normal)) { "Use 2 to 40 letters and spaces" }
        update { copy(triggerPhrase = normal) }
    }

    suspend fun clearTriggerPhrase() = update { copy(triggerPhrase = "") }

    /** Saves the satellite SOS message after [CompactSos.normaliseMessage]; throws if it can't be sent. */
    suspend fun setSosMessage(message: String) {
        val normal = CompactSos.normaliseMessage(message)
        require(CompactSos.isValidMessage(normal)) { "Message must fit the compact SOS" }
        update { copy(sosMessage = normal) }
    }

    /**
     * The saved satellite SOS message, read from the file rather than [state], so it works while
     * locked before any screen has called [load]. Null when none is saved.
     */
    suspend fun sosMessage(): String? = mutex.withLock {
        withContext(Dispatchers.IO) { read().sosMessage.ifEmpty { null } }
    }

    /** Saves who live location sharing goes to (#57). */
    suspend fun setLocationAudience(audience: LocationAudience) {
        require(isValidAudience(audience)) { "Invalid location audience" }
        update { copy(locationAudience = audience) }
    }

    /**
     * The saved location audience, read from the file rather than [state], so the sharing service
     * works while locked in a fresh process.
     */
    suspend fun locationAudience(): LocationAudience = mutex.withLock {
        withContext(Dispatchers.IO) { read().locationAudience }
    }

    /** Call after local erasure/sign-out so an old account's phrase is not kept in memory. */
    fun forgetInMemory() {
        mutableState.value = PrivateSettingsState()
    }

    private suspend fun update(transform: PrivateSettingsState.() -> PrivateSettingsState) = mutex.withLock {
        withContext(Dispatchers.IO) {
            // Read before every write so a route opened before load cannot overwrite another field.
            val next = read().transform()
            write(next)
            mutableState.value = next
        }
    }

    private fun read(): PrivateSettingsState {
        if (!file.isFile) return PrivateSettingsState()
        val bytes = file.readBytes()
        require(bytes.size in 30..16384) { "Invalid settings data" }
        return DataInputStream(bytes.inputStream()).use { input ->
            check(input.readInt() == MAGIC)
            val version = input.readUnsignedByte()
            check(version in LEGACY_VERSION..VERSION)
            val ivSize = input.readUnsignedByte()
            check(ivSize == 12)
            val iv = ByteArray(ivSize).also(input::readFully)
            val ciphertext = ByteArray(input.available()).also(input::readFully)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKeys.key(KEY_ALIAS), GCMParameterSpec(128, iv))
            val plaintext = cipher.doFinal(ciphertext)
            try {
                DataInputStream(plaintext.inputStream()).use { data ->
                    val language = HiddenAppLanguage.fromTag(data.readUTF())
                    val phrase = data.readUTF()
                    val theme = if (version >= THEME_VERSION) HiddenAppTheme.fromTag(data.readUTF()) else HiddenAppTheme.SYSTEM
                    val sosMessage = if (version >= SOS_VERSION) data.readUTF() else ""
                    val audience = if (version >= 4) readAudience(data) else LocationAudience()
                    val shortcuts = if (version >= 5) List(data.readUnsignedByte().also { check(it == 0 || it == 3) }) { data.readUTF() } else emptyList()
                    val shake = if (version >= SHAKE_VERSION) data.readBoolean() else false
                    PrivateSettingsState(language, phrase, theme, sosMessage, audience, shortcuts, shake,
                        version >= 7 && data.readBoolean(), version >= 7 && data.readBoolean(),
                        version >= 7 && data.readBoolean(), if (version >= 7) data.readUTF() else "",
                        if (version >= 7) data.readUTF() else "").also {
                        check(data.available() == 0)
                        check(it.triggerPhrase.isEmpty() || isValidTriggerPhrase(it.triggerPhrase))
                        check(it.sosMessage.isEmpty() || CompactSos.isValidMessage(it.sosMessage))
                        check(isValidAudience(it.locationAudience))
                    }
                }
            } finally {
                plaintext.fill(0)
            }
        }
    }

    private fun write(state: PrivateSettingsState) {
        val secret = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use {
                it.writeUTF(state.language.languageTag)
                it.writeUTF(state.triggerPhrase)
                it.writeUTF(state.theme.tag)
                it.writeUTF(state.sosMessage)
                it.writeBoolean(state.locationAudience.admins)
                val uids = state.locationAudience.trustedUids.sorted()
                it.writeByte(uids.size)
                uids.forEach(it::writeUTF)
                it.writeByte(state.dashboardShortcuts.size)
                state.dashboardShortcuts.forEach(it::writeUTF)
                it.writeBoolean(state.shakeVoiceNote)
                it.writeBoolean(state.fullHome)
                it.writeBoolean(state.warningDismissed)
                it.writeBoolean(state.betaAccepted)
                it.writeUTF(state.guideProgress)
                it.writeUTF(state.lastIntakeId)
            }
        }.toByteArray()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKeys.key(KEY_ALIAS))
            val ciphertext = cipher.doFinal(secret)
            val encoded = ByteArrayOutputStream().also { bytes ->
                DataOutputStream(bytes).use {
                    it.writeInt(MAGIC)
                    it.writeByte(VERSION)
                    it.writeByte(cipher.iv.size)
                    it.write(cipher.iv)
                    it.write(ciphertext)
                }
            }.toByteArray()
            writeAtomically(file, encoded)
        } finally {
            secret.fill(0)
        }
    }

    companion object {
        const val FILE_NAME = "private_settings.bin"
        const val KEY_ALIAS = "deals_private_settings"
        private const val MAGIC = 0x44505354
        private const val LEGACY_VERSION = 1
        /** Version 2 added the theme. */
        private const val THEME_VERSION = 2
        /** Version 3 added the satellite SOS message (47.3). */
        private const val SOS_VERSION = 3

        /** Version 4 added the live location audience (#57). */
        private const val VERSION = 7

        /** Version 6 added the shake-to-record switch (#123). */
        private const val SHAKE_VERSION = 6

        /** The most trusted contacts one audience may name; the server allows the same. */
        const val MAX_AUDIENCE = 50
        private val AUDIENCE_UID = Regex("^[A-Za-z0-9_-]{1,128}$")

        fun isValidAudience(audience: LocationAudience): Boolean =
            audience.trustedUids.size <= MAX_AUDIENCE && audience.trustedUids.all(AUDIENCE_UID::matches)

        private fun readAudience(data: DataInputStream): LocationAudience {
            val admins = data.readBoolean()
            val count = data.readUnsignedByte()
            check(count <= MAX_AUDIENCE)
            return LocationAudience(trustedUids = List(count) { data.readUTF() }.toSet(), admins = admins)
        }

        fun normaliseTriggerPhrase(phrase: String): String = phrase.trim().replace(Regex("\\s+"), " ")

        fun isValidTriggerPhrase(phrase: String): Boolean =
            phrase.length in 2..40 && phrase.split(' ').any { it.length >= 2 } &&
                phrase.all { it.isLetter() || it == ' ' }
    }
}
