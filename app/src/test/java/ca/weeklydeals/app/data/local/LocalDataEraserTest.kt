package ca.weeklydeals.app.data.local

import android.content.Context
import ca.weeklydeals.app.data.crypto.DuressConfigStore
import ca.weeklydeals.app.data.crypto.DuressPin
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import ca.weeklydeals.app.data.settings.PrivateSettingsStore
import ca.weeklydeals.app.data.sound.VoskModelInstaller
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LocalDataEraserTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var keyDir: File
    private lateinit var docsDir: File
    private val keystore = FakeKeystore()
    private val events = mutableListOf<String>()
    private var closeOutbox: () -> Unit = { events += "outbox closed" }

    private val eraser
        get() = LocalDataEraser(
            context = context,
            docsDir = docsDir,
            keyDir = keyDir,
            keystore = keystore,
            closeOutbox = { closeOutbox() },
            signOut = { events += "signed out" },
        )

    @Before
    fun setUp() {
        keyDir = Files.createTempDirectory("deals-keys").toFile()
        docsDir = Files.createTempDirectory("deals-docs").toFile()
        LocalDataEraser.KEY_FILES.forEach { File(keyDir, it).writeBytes(byteArrayOf(1, 2, 3)) }
        File(docsDir, "doc-1.bin").writeBytes(byteArrayOf(4, 5, 6))
        LocalDataEraser.DATABASES.forEach { name ->
            context.getDatabasePath(name).apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(7))
        }
        prefs(MESSAGE_KEYS).edit().putString("private-abc", "wrapped-key").commit()
        prefs(NOTIFICATION_OFFER).edit().putBoolean("offered", true).commit()
        prefs(DEAL_CACHE).edit().putString("deals", "[milk 2.99]").commit()
        File(context.cacheDir, "preview.tmp").writeBytes(byteArrayOf(8))
        keystore.entries += LocalDataEraser.KEYSTORE_ALIASES + listOf(MESSAGE_ALIAS, OTHER_APP_ALIAS)
    }

    @After
    fun tearDown() {
        keyDir.deleteRecursively()
        docsDir.deleteRecursively()
    }

    private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Test
    fun `erases every database, key, file and preference on the phone, then signs out`() {
        assertTrue(eraser.erase())

        assertEquals(setOf(OTHER_APP_ALIAS), keystore.entries)
        LocalDataEraser.KEY_FILES.forEach { assertFalse(it, File(keyDir, it).exists()) }
        LocalDataEraser.DATABASES.forEach { assertFalse(it, context.getDatabasePath(it).exists()) }
        assertFalse(docsDir.exists())
        assertTrue(prefs(MESSAGE_KEYS).all.isEmpty())
        assertTrue(prefs(NOTIFICATION_OFFER).all.isEmpty())
        assertTrue(context.cacheDir.listFiles().orEmpty().isEmpty())
        assertEquals(listOf("outbox closed", "signed out"), events)
    }

    @Test
    fun `afterwards there is no PIN, as on a fresh install`() {
        eraser.erase()

        val gate = KeyManager(context, File(keyDir, KeyManager.GATE_FILE_NAME), WrapKeyProvider { error("unused") })
        assertFalse(gate.isSetUp())
    }

    @Test
    fun `the public deal cache is kept so the cover still shows deals`() {
        eraser.erase()

        assertEquals("[milk 2.99]", prefs(DEAL_CACHE).getString("deals", null))
    }

    @Test
    fun `private language and voice trigger settings file and wrapping key are erased`() {
        // Explicit coverage prevents a future change to the eraser lists from leaving this phrase behind.
        val phraseFile = File(keyDir, PrivateSettingsStore.FILE_NAME)
        assertTrue(phraseFile.isFile)
        assertTrue(PrivateSettingsStore.KEY_ALIAS in keystore.entries)

        assertTrue(eraser.erase())

        assertFalse(phraseFile.exists())
        assertFalse(PrivateSettingsStore.KEY_ALIAS in keystore.entries)
    }

    @Test
    fun `duress PIN, decoy config and their wrapping keys are erased`() {
        val pinFile = File(keyDir, DuressPin.FILE_NAME)
        val configFile = File(keyDir, DuressConfigStore.FILE_NAME)
        assertTrue(pinFile.isFile)
        assertTrue(configFile.isFile)
        assertTrue(DuressPin.ALIAS in keystore.entries)
        assertTrue(DuressConfigStore.ALIAS in keystore.entries)

        assertTrue(eraser.erase())

        assertFalse(pinFile.exists())
        assertFalse(configFile.exists())
        assertFalse(DuressPin.ALIAS in keystore.entries)
        assertFalse(DuressConfigStore.ALIAS in keystore.entries)
    }

    @Test
    fun `the Keystore keys go before any file, so leftovers are unreadable`() {
        keystore.onDelete = { events += "key deleted, gate file present: ${File(keyDir, KeyManager.GATE_FILE_NAME).exists()}" }

        eraser.erase()

        assertEquals("key deleted, gate file present: true", events.first())
        assertTrue(events.indexOf("outbox closed") > events.lastIndexOf(events.first()))
    }

    @Test
    fun `a failing step does not stop the others`() {
        keystore.failing = KeyManager.WRAP_ALIAS
        closeOutbox = { error("work manager down") }

        assertFalse(eraser.erase())

        assertEquals(setOf(KeyManager.WRAP_ALIAS, OTHER_APP_ALIAS), keystore.entries)
        LocalDataEraser.KEY_FILES.forEach { assertFalse(it, File(keyDir, it).exists()) }
        LocalDataEraser.DATABASES.forEach { assertFalse(it, context.getDatabasePath(it).exists()) }
        assertFalse(docsDir.exists())
        assertTrue(prefs(MESSAGE_KEYS).all.isEmpty())
        assertEquals(listOf("signed out"), events)
    }

    @Test
    fun `the copied voice trigger model is deleted`() {
        val model = File(keyDir, VoskModelInstaller.ASSET_DIR).apply { mkdirs() }
        File(model, "am/final.mdl").apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(1))

        assertTrue(eraser.erase())

        assertFalse(model.exists())
    }

    @Test
    fun `erasing again with nothing left succeeds`() {
        assertTrue(eraser.erase())

        assertTrue(eraser.erase())
    }

    @Test
    fun `an object still holding the message preferences cannot write the old keys back`() {
        val heldByCipher = prefs(MESSAGE_KEYS)

        eraser.erase()
        heldByCipher.edit().putString("public-abc", "new").commit()

        assertNull(prefs(MESSAGE_KEYS).getString("private-abc", null))
    }

    private class FakeKeystore : KeystoreEntries {
        val entries = mutableSetOf<String>()
        var failing: String? = null
        var onDelete: () -> Unit = {}

        override fun aliases() = entries.toList()

        override fun delete(alias: String) {
            onDelete()
            if (alias == failing) error("keystore busy")
            entries -= alias
        }
    }

    private companion object {
        const val MESSAGE_KEYS = "message_key_material_v1"
        const val NOTIFICATION_OFFER = "deal_alerts"
        const val DEAL_CACHE = "public_deal_cache"
        const val MESSAGE_ALIAS = "weeklydeals.message.wrap.5f2c"
        const val OTHER_APP_ALIAS = "some_library_key"
    }
}
