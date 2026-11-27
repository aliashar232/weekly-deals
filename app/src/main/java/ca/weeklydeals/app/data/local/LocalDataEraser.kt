package ca.weeklydeals.app.data.local

import android.annotation.SuppressLint
import android.content.Context
import ca.weeklydeals.app.data.crypto.AlertCode
import ca.weeklydeals.app.data.crypto.DuressConfigStore
import ca.weeklydeals.app.data.crypto.DuressPin
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.crypto.PendingAttempts
import ca.weeklydeals.app.data.crypto.PinOwner
import ca.weeklydeals.app.data.notifications.NotificationOffer
import ca.weeklydeals.app.data.outbox.OutboxDatabase
import ca.weeklydeals.app.data.outbox.OutboxKeyStore
import ca.weeklydeals.app.data.remote.AndroidConversationMessageCipher
import ca.weeklydeals.app.data.trusted.TrustedVaultKeyStore
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.data.sound.VoskModelInstaller
import java.io.File
import java.security.KeyStore

/** The AndroidKeyStore entries the eraser deletes; a fake in tests, which have no AndroidKeyStore. */
interface KeystoreEntries {
    fun aliases(): List<String>

    fun delete(alias: String)
}

class AndroidKeystoreEntries : KeystoreEntries {
    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    override fun aliases(): List<String> = keyStore().aliases().toList()

    override fun delete(alias: String) = keyStore().deleteEntry(alias)
}

/**
 * Data Erase on the phone (backlog 13.2, design doc 3.3.3.e): deletes the databases, the Keystore
 * keys and every file that holds the survivor's data, then signs the account out. Afterwards the
 * app is like a fresh install: no PIN, no alert code, nothing queued. The public deal cache is
 * kept so the cover still shows deals.
 *
 * The Keystore keys go first. Flash storage cannot be reliably overwritten, but every database
 * and wrapped-key file is encrypted under one of these keys, so once they are gone any leftover
 * bytes are unreadable, even if the phone dies halfway through.
 *
 * Every step runs even if an earlier one fails, and nothing is logged. Cloud data is deleted
 * separately (13.3), and must be deleted before this, while the account is still signed in.
 * Call while locked and off the main thread.
 */
class LocalDataEraser(
    private val context: Context,
    /** `filesDir/docs/`, the encrypted documents. */
    private val docsDir: File,
    /** Where the gate and wrapped-key files live. */
    private val keyDir: File = context.noBackupFilesDir,
    private val keystore: KeystoreEntries = AndroidKeystoreEntries(),
    /** Stops the outbox worker and closes its database, so the file can be deleted. */
    private val closeOutbox: () -> Unit,
    private val signOut: () -> Unit,
) {

    /** Returns true when every step succeeded. Safe to repeat. */
    fun erase(): Boolean = listOf(
        { ca.weeklydeals.app.data.export.EvidenceExports.clearAll() },
        ::deleteKeystoreKeys,
        ::deleteKeyFiles,
        ::deleteVoiceModel,
        closeOutbox,
        ::deleteDatabases,
        { check(!docsDir.exists() || docsDir.deleteRecursively()) },
        ::deleteChapterState,
        ::deletePreferences,
        ::emptyCache,
        ::deleteVoicePackets,
        signOut,
    ).map { step -> runCatching(step).isSuccess }.all { it }

    private fun deleteKeystoreKeys() {
        val ours = keystore.aliases().filter {
            it in KEYSTORE_ALIASES || it.startsWith(AndroidConversationMessageCipher.WRAPPING_KEY_PREFIX)
        }
        check(ours.count { alias -> runCatching { keystore.delete(alias) }.isFailure } == 0)
    }

    private fun deleteKeyFiles() {
        check(KEY_FILES.map { File(keyDir, it) }.all { !it.exists() || it.delete() })
    }

    // The generic speech model copied out for the voice trigger (39.3): not personal data, but a
    // large speech-model folder left behind would hint that the feature was used.
    private fun deleteVoiceModel() {
        val model = File(keyDir, VoskModelInstaller.ASSET_DIR)
        check(!model.exists() || model.deleteRecursively())
    }

    private fun deleteChapterState() {
        val file = File(context.filesDir, ca.weeklydeals.app.data.chapter.ChapterStore.FILE_NAME)
        check(!file.exists() || file.delete())
    }

    private fun deleteDatabases() {
        DATABASES.forEach(context::deleteDatabase)
        check(DATABASES.none { context.getDatabasePath(it).exists() })
    }

    // core-ktx's edit {} is only a transitive dependency here, so use the platform API; commit,
    // not apply, because the clear must be on disk before the file is deleted.
    @SuppressLint("UseKtx", "ApplySharedPref")
    private fun deletePreferences() {
        check(
            PREFERENCES.count { name ->
                // Clearing first also empties the in-memory copy other objects hold, which would
                // otherwise write the old keys back on their next save.
                context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
                !context.deleteSharedPreferences(name)
            } == 0,
        )
    }

    private fun deleteVoicePackets() {
        val directory = File(context.noBackupFilesDir, "voice_pending")
        check(!directory.exists() || directory.deleteRecursively())
    }

    private fun emptyCache() {
        check(context.cacheDir.listFiles().orEmpty().all { it.deleteRecursively() })
    }

    companion object {
        val KEYSTORE_ALIASES = setOf(
            KeyManager.WRAP_ALIAS,
            PendingAttempts.ALIAS,
            AlertCode.ALIAS,
            DuressPin.ALIAS,
            DuressConfigStore.ALIAS,
            OutboxKeyStore.WRAP_ALIAS,
            TrustedVaultKeyStore.WRAP_ALIAS,
            PrivateSettingsStore.KEY_ALIAS,
            ca.weeklydeals.app.data.checkin.EncryptedCheckInStore.KEY_ALIAS,
            ca.weeklydeals.app.data.codesign.EncryptedCoDesignStore.KEY_ALIAS,
        )

        val KEY_FILES = listOf(
            KeyManager.GATE_FILE_NAME,
            PasscodeGate.STATE_FILE_NAME,
            PendingAttempts.FILE_NAME,
            PinOwner.FILE_NAME,
            AlertCode.FILE_NAME,
            DuressPin.FILE_NAME,
            DuressConfigStore.FILE_NAME,
            OutboxKeyStore.FILE_NAME,
            TrustedVaultKeyStore.FILE_NAME,
            PrivateSettingsStore.FILE_NAME,
            ca.weeklydeals.app.data.checkin.EncryptedCheckInStore.FILE_NAME,
            ca.weeklydeals.app.data.codesign.EncryptedCoDesignStore.FILE_NAME,
        )

        val DATABASES = listOf(DealsDatabase.FILE_NAME, DealsDatabase.TRUSTED_FILE_NAME, OutboxDatabase.FILE_NAME)

        /** The public deal cache is not here on purpose: it holds no user data. */
        val PREFERENCES = listOf(
            AndroidConversationMessageCipher.PREFERENCES,
            NotificationOffer.PREFERENCES,
            // The chosen cover and the weather cover's cached forecast and saved cities (13.2).
            ca.weeklydeals.app.data.weather.CoverVariantStore.PREFS_NAME,
            ca.weeklydeals.app.ui.techsafety.TechSafetyStore.PREFS_NAME,
        )
    }
}
