package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.*
import ca.weeklydeals.app.data.remote.DocumentTransferCipher
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentsArchiveTest {
    private lateinit var db: DealsDatabase
    private lateinit var directory: File
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java).allowMainThreadQueries().build()
        directory = Files.createTempDirectory("document-test-").toFile()
    }
    @After fun close() { db.close(); directory.deleteRecursively() }
    @Test fun documentImportEncryptsBytesAndDefaultsToPrivate() = runTest {
        val repo = DocumentRepository(db.documentDao, db.documentKeysetDao, directory)
        val bytes = "PRIVATE DOCUMENT CONTENT".toByteArray()
        val original = bytes.copyOf()
        val document = repo.add("sample.txt", "text/plain", bytes, DocCategory.LEGAL, sensitive = true)
        assertFalse(document.shared)
        assertTrue(document.sensitive)
        assertTrue(bytes.all { it == 0.toByte() })
        assertFalse(File(document.encryptedPath).readBytes().contentEquals(original))
        assertArrayEquals(original, repo.read(document.id))
        assertTrue(repo.sharedFiles().isEmpty())
    }
    @Test fun transferUsesIndependentAuthenticatedPerDocumentEncryption() {
        val bytes = "SHARED DOCUMENT".toByteArray()
        val key = DocumentTransferCipher.newKey()
        val encrypted = DocumentTransferCipher.encrypt("document-id", bytes, key)
        assertFalse(encrypted.contentEquals(bytes))
        assertArrayEquals(bytes, DocumentTransferCipher.decrypt("document-id", encrypted, key))
        try { DocumentTransferCipher.decrypt("other-document", encrypted, key); fail("AAD must bind the document") }
        catch (_: java.security.GeneralSecurityException) { }
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        try { DocumentTransferCipher.decrypt("document-id", encrypted, key); fail("Tampering must be rejected") }
        catch (_: java.security.GeneralSecurityException) { }
    }
    @Test fun missingAndCorruptedEncryptedDocumentsNeverReturnPlaintext() = runTest {
        val repo = DocumentRepository(db.documentDao, db.documentKeysetDao, directory)
        val document = repo.add("photo.png", "image/png", byteArrayOf(1, 2, 3))
        val encryptedFile = File(document.encryptedPath)
        encryptedFile.writeBytes(byteArrayOf(1, 2, 3))
        try { repo.read(document.id); fail("Corrupt encrypted file must be rejected") }
        catch (_: java.security.GeneralSecurityException) { }
        encryptedFile.delete()
        assertNull(repo.read(document.id))
        assertNull(repo.read("missing-document"))
        assertFalse(repo.get(document.id)!!.shared)
    }
    @Test fun archiveIsReadOnlyAndDeletionCascadesAndBlocksSyncRecreation() = runTest {
        val repo = MessageRepository(db.conversationDao, db.messageDao)
        // Firestore's new pairing/conversation IDs are owner:trusted strings.
        val conversation = repo.remoteThread("owner:trusted")!!
        repo.send(conversation.id, "History to preserve")
        try { repo.deleteArchived(conversation.id); fail("Active deletion must be rejected") }
        catch (_: IllegalArgumentException) { }
        repo.archive(conversation.id)
        assertEquals(listOf(conversation.copy(archived = true)), repo.observeArchived().first())
        assertNull(repo.send(conversation.id, "Rejected"))
        assertFalse(repo.receiveRemote(conversation.id, "later", "Rejected", 1, false))
        assertEquals(1, db.messageDao.countFor(conversation.id))
        repo.deleteArchived(conversation.id)
        assertEquals(0, db.messageDao.countFor(conversation.id))
        assertNull(repo.remoteThread("owner:trusted"))
        assertFalse(repo.receiveRemote(conversation.id, "later", "Rejected", 1, false))
    }
    @Test fun migrationPreservesVersionOneDocumentsAndNotes() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val name = "migration-${java.util.UUID.randomUUID()}.db"
        val schemaFile = listOf(File("schemas/ca.weeklydeals.app.data.local.DealsDatabase/1.json"),
            File("app/schemas/ca.weeklydeals.app.data.local.DealsDatabase/1.json")).first { it.exists() }
        val schema = org.json.JSONObject(schemaFile.readText()).getJSONObject("database")
        context.getDatabasePath(name).parentFile?.mkdirs()
        val legacy = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        try {
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                legacy.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.optJSONArray("indices") ?: org.json.JSONArray()
                for (i in 0 until indices.length()) legacy.execSQL(indices.getJSONObject(i).getString("createSql").replace("${'$'}{TABLE_NAME}", entity.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) legacy.execSQL(setup.getString(i))
            legacy.execSQL("INSERT INTO documents VALUES ('old-document','LEGAL','old.txt','text/plain','encrypted-path','checksum',10,0,100)")
            legacy.execSQL("INSERT INTO notes (id,type,title,body,createdAt,updatedAt,shared) VALUES ('old-note','NOTE','Private','Preserved note',100,100,0)")
            legacy.version = 1
        } finally { legacy.close() }
        val migrated = Room.databaseBuilder(context, DealsDatabase::class.java, name).addMigrations(*DealsDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val document = migrated.documentDao.get("old-document")!!
            assertEquals("old.txt", document.fileName)
            assertFalse(document.sensitive)
            assertFalse(document.shared)
            assertEquals("Preserved note", migrated.noteDao.get("old-note")!!.body)
            assertFalse(migrated.conversationDao.wasDeleted("new-id"))
        } finally { migrated.close(); context.deleteDatabase(name) }
    }
}
