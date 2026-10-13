package ca.weeklydeals.app

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.remote.AndroidConversationMessageCipher
import ca.weeklydeals.app.data.remote.DocumentTransferCipher
import ca.weeklydeals.app.data.repository.DocumentRepository
import ca.weeklydeals.app.data.repository.MessageRepository
import ca.weeklydeals.app.ui.documents.DocumentPreview
import ca.weeklydeals.app.ui.documents.renderDocument
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentsArchivePersistenceTest {
    @Test fun encryptedMigrationPreservesPrivateDataAndDeletedHistoryStaysDeleted() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val filename = "documents-archive-${UUID.randomUUID()}.db"
        val directory = File(context.cacheDir, "ciphertext-documents-${UUID.randomUUID()}")
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        System.loadLibrary("sqlcipher")
        val schema = JSONObject(instrumentation.context.assets.open("ca.weeklydeals.app.data.local.DealsDatabase/1.json")
            .bufferedReader().use { it.readText() }).getJSONObject("database")
        val helper = SupportOpenHelperFactory(key).create(SupportSQLiteOpenHelper.Configuration.builder(context).name(filename)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (index in 0 until entities.length()) {
                        val row = entities.getJSONObject(index)
                        db.execSQL(row.getString("createSql").replace("${'$'}{TABLE_NAME}", row.getString("tableName")))
                        val indices = row.optJSONArray("indices") ?: org.json.JSONArray()
                        for (i in 0 until indices.length()) db.execSQL(indices.getJSONObject(i).getString("createSql").replace("${'$'}{TABLE_NAME}", row.getString("tableName")))
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                    db.execSQL("INSERT INTO notes (id,type,title,body,createdAt,updatedAt,shared) VALUES ('migration-note','NOTE','Private','Preserved private note',1,1,0)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
        helper.writableDatabase
        helper.close()
        fun open() = Room.databaseBuilder(context, DealsDatabase::class.java, filename)
            .openHelperFactory(SupportOpenHelperFactory(key)).addMigrations(*DealsDatabase.ALL_MIGRATIONS).build()
        var db = open()
        try {
            assertEquals("Preserved private note", db.noteDao.get("migration-note")!!.body)
            val documents = DocumentRepository(db.documentDao, db.documentKeysetDao, directory)
            val plain = "FICTIONAL PRIVATE DOCUMENT".toByteArray()
            val original = plain.copyOf()
            val row = documents.add("private.txt", "text/plain", plain, DocCategory.LEGAL, sensitive = true)
            assertFalse(row.shared)
            assertFalse(File(row.encryptedPath).readBytes().contentEquals(original))
            val messages = MessageRepository(db.conversationDao, db.messageDao)
            val thread = messages.remoteThread("fictional-remote-thread")!!
            messages.send(thread.id, "Archive this history")
            messages.archive(thread.id)
            db.close(); db = open()
            assertArrayEquals(original, DocumentRepository(db.documentDao, db.documentKeysetDao, directory).read(row.id))
            assertTrue(db.conversationDao.get(thread.id)!!.archived)
            val reopened = MessageRepository(db.conversationDao, db.messageDao)
            assertNull(reopened.send(thread.id, "Cannot edit archive"))
            assertEquals(1, db.messageDao.countFor(thread.id))
            reopened.deleteArchived(thread.id)
            db.close(); db = open()
            assertNull(MessageRepository(db.conversationDao, db.messageDao).remoteThread(thread.id))
            assertEquals(0, db.messageDao.countFor(thread.id))
            assertEquals("Preserved private note", db.noteDao.get("migration-note")!!.body)
        } finally { db.close(); key.fill(0); context.deleteDatabase(filename); directory.deleteRecursively() }
    }

    @Test fun authorizedAdminCanUnwrapOnlyItsCaseDocumentKeyAndPreviewPdfInMemory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val owner = AndroidConversationMessageCipher(context) { "document-owner-$suffix" }
        val admin = AndroidConversationMessageCipher(context) { "document-admin-$suffix" }
        val other = AndroidConversationMessageCipher(context) { "document-other-$suffix" }
        val case = "document-case:$suffix"
        owner.rememberPeerKey(case, admin.publicKeyForCurrentUser())
        admin.rememberPeerKey(case, owner.publicKeyForCurrentUser())
        other.rememberPeerKey(case, owner.publicKeyForCurrentUser())
        val pdf = android.graphics.pdf.PdfDocument()
        val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(300, 400, 1).create())
        page.canvas.drawText("FICTIONAL SHARED DOCUMENT", 15f, 30f, android.graphics.Paint())
        pdf.finishPage(page)
        val output = ByteArrayOutputStream(); pdf.writeTo(output); pdf.close()
        val bytes = output.toByteArray()
        val key = DocumentTransferCipher.newKey()
        val encrypted = DocumentTransferCipher.encrypt(suffix, bytes, key)
        val wrapped = owner.encrypt(case, "$suffix:" + Base64.getEncoder().encodeToString(key))
        assertNotEquals(Base64.getEncoder().encodeToString(key), wrapped)
        val adminKey = Base64.getDecoder().decode(admin.decrypt(case, wrapped).substringAfter(':'))
        val decrypted = DocumentTransferCipher.decrypt(suffix, encrypted, adminKey)
        assertArrayEquals(bytes, decrypted)
        try { other.decrypt(case, wrapped); fail("Unpaired viewer cannot unwrap") }
        catch (_: java.security.GeneralSecurityException) { }
        val preview = renderDocument(DocumentPreview("fictional.pdf", "application/pdf", decrypted), 0)
        assertNotNull(preview.bitmap)
        assertEquals(1, preview.pages)
        preview.bitmap!!.recycle()
        key.fill(0); adminKey.fill(0); decrypted.fill(0); bytes.fill(0)
        Unit
    }
}
