package ca.weeklydeals.app

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.security.SecureRandom
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EncryptedSchema11MigrationTest {
    @Test fun productionOnboardingLayoutSurvives() = migrate(story59 = false)
    @Test fun story59ResourceHoursLayoutSurvives() = migrate(story59 = true)

    private fun migrate(story59: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val filename = "migration-test-${UUID.randomUUID()}.db"
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val schema = instrumentation.context.assets.open("${DealsDatabase::class.java.name}/${if (story59) 9 else 10}.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        System.loadLibrary("sqlcipher")
        try {
            val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(filename)
                .callback(object : SupportSQLiteOpenHelper.Callback(10) {
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val tables = schema.getJSONArray("entities")
                        for (index in 0 until tables.length()) {
                            val table = tables.getJSONObject(index)
                            val name = table.getString("tableName")
                            db.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                            table.optJSONArray("indices")?.let { indices ->
                                for (i in 0 until indices.length()) {
                                    db.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", name))
                                }
                            }
                        }
                        db.execSQL("INSERT INTO notes (id, type, title, body, createdAt, updatedAt, shared) VALUES ('n', 'NOTE', '', 'test note', 1, 1, 0)")
                        db.execSQL("INSERT INTO contacts (id, name, phoneE164, relationship, privateNote, safeToStay, sosRecipient, sosTextStyle, priority) VALUES ('p', 'Test', '+17805550123', 'Friend', 'test private note', 'YES', 0, 'PLAIN', 0)")
                        db.execSQL("INSERT INTO resources (id, name, category, open24h, source) VALUES ('r', 'Test', 'HOTLINE', 0, 'USER')")
                        if (story59) {
                            db.execSQL("ALTER TABLE resources ADD COLUMN weeklyHours TEXT")
                            db.execSQL("UPDATE resources SET weeklyHours = '2 12:00-15:00'")
                        } else {
                            db.execSQL("INSERT INTO onboarding VALUES ('me', 2, 0, 1, 'id', 'test progress')")
                        }
                    }
                }).build()
            SupportOpenHelperFactory(key).create(config).use { it.writableDatabase }
            val db = DealsDatabase.open(context, key, filename)
            try {
                runBlocking {
                    assertEquals(11, db.openHelper.writableDatabase.version)
                    assertEquals("test note", db.noteDao.get("n")?.body)
                    assertEquals("test private note", db.contactDao.get("p")?.privateNote)
                    assertEquals("Test", db.resourceDao.get("r")?.name)
                    assertEquals(if (story59) "2 12:00-15:00" else null, db.resourceDao.get("r")?.weeklyHours)
                    assertEquals(if (story59) null else "test progress", db.onboardingDao.get()?.documentNotes)
                }
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(filename)
            key.fill(0)
        }
    }
}
