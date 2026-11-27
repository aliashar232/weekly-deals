package ca.weeklydeals.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import ca.weeklydeals.app.data.local.entity.LastLocationEntity
import ca.weeklydeals.app.data.local.entity.NearbyPlaceEntity
import ca.weeklydeals.app.data.nearby.NearbyCategory
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Migrates real version-1 and version-2 databases (built from the committed `1.json` and `2.json`
 * schemas) to the current version. Room validates every table against the current schema when it
 * opens the migrated file, so a CREATE TABLE that drifts from the entity fails here.
 *
 * `MigrationTestHelper` needs the schemas as instrumentation assets, which only the androidTest
 * source set gets, so this test builds the version-1 file itself from the exported JSON.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DealsDatabaseMigrationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(DB_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun `migrating a version 1 database to the current version adds last_location and keeps rows`() = runTest {
        createDatabase(version = 1)
        assertMigratedToCurrent()
    }

    // A phone that already runs the version 2 schema (documents.sensitive, deleted_conversations).
    @Test
    fun `migrating a version 2 database to the current version adds last_location and keeps rows`() = runTest {
        createDatabase(version = 2)
        assertMigratedToCurrent()
    }

    @Test
    fun `migrating a version 3 database to the current version adds encrypted note photos`() = runTest {
        createDatabase(version = 3)
        assertMigratedToCurrent()
    }

    @Test
    fun `migration 2 to 3 SQL matches the exported version 3 schema`() {
        val expected = schema(3).entity("last_location").getString("createSql")
            .replace("\${TABLE_NAME}", "last_location")
        val recorder = RecordingDatabase()
        DealsDatabase.MIGRATION_2_3.migrate(recorder.proxy)
        assertEquals(listOf(expected), recorder.statements)
    }

    @Test
    fun `migration 3 to 4 SQL matches the exported version 4 schema`() {
        val expectedTable = schema(4).entity("note_photos").getString("createSql")
            .replace("\${TABLE_NAME}", "note_photos")
        val expectedIndex = schema(4).entity("note_photos").getJSONArray("indices")
            .getJSONObject(0).getString("createSql").replace("\${TABLE_NAME}", "note_photos")
        val recorder = RecordingDatabase()
        DealsDatabase.MIGRATION_3_4.migrate(recorder.proxy)
        assertEquals(listOf(expectedTable, expectedIndex), recorder.statements)
    }

    @Test
    fun `migrating a version 4 database adds message expiry and keeps messages that never expire`() = runTest {
        createDatabase(version = 4) { db ->
            db.execSQL("INSERT INTO conversations (id, kind, archived) VALUES ('c1', 'TRUSTED', 0)")
            db.execSQL(
                "INSERT INTO messages (id, conversationId, outgoing, body, sentAt, status) " +
                    "VALUES ('m1', 'c1', 1, 'kept', 1, 'SENT')",
            )
        }
        assertMigratedToCurrent { db ->
            val message = db.messageDao.getById("m1")
            assertEquals("kept", message?.body)
            assertNull(message?.expiresAt)
        }
    }

    @Test
    fun `migration 4 to 5 SQL matches the exported version 5 schema`() {
        val expectedIndex = schema(5).entity("messages").getJSONArray("indices").let { indices ->
            (0 until indices.length()).map { indices.getJSONObject(it) }
                .single { it.getString("name") == "index_messages_expiresAt" }
                .getString("createSql").replace("\${TABLE_NAME}", "messages")
        }
        val column = schema(5).entity("messages").getJSONArray("fields").let { fields ->
            (0 until fields.length()).map { fields.getJSONObject(it) }.single { it.getString("columnName") == "expiresAt" }
        }
        assertEquals("INTEGER", column.getString("affinity"))
        assertEquals(false, column.optBoolean("notNull", false))

        val recorder = RecordingDatabase()
        DealsDatabase.MIGRATION_4_5.migrate(recorder.proxy)
        assertEquals(listOf("ALTER TABLE `messages` ADD COLUMN `expiresAt` INTEGER", expectedIndex), recorder.statements)
    }

    @Test
    fun `migrations run in version order with no gaps`() {
        val steps = DealsDatabase.ALL_MIGRATIONS.map { it.startVersion to it.endVersion }
        assertEquals(listOf(1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 6 to 7, 7 to 8, 8 to 9, 9 to 10, 10 to 11, 11 to 12, 12 to 13), steps)
    }

    @Test fun productionVersion5KeepsExpiryWhenAddingPrivatePreparationTables() = runTest {
        createDatabase(5) { db ->
            db.execSQL("INSERT INTO conversations (id, kind, archived) VALUES ('c1', 'TRUSTED', 0)")
            db.execSQL("INSERT INTO messages (id, conversationId, outgoing, body, sentAt, status, expiresAt) VALUES ('m1', 'c1', 1, 'kept', 1, 'SENT', 9999999)")
        }
        assertMigratedToCurrent { db ->
            assertEquals(9999999L, db.messageDao.getById("m1")?.expiresAt)
            assertNull(db.preparationDao.medical())
        }
    }

    @Test fun japeshVersion5KeepsMedicalAndPlanWhileAddingMessageExpiry() = runTest {
        createDatabase(5, legacyPreparation = true) { db ->
            db.execSQL("INSERT INTO medical_info VALUES ('me', 'Test allergy', '', '', '', 1)")
            db.execSQL("INSERT INTO safety_plan VALUES ('me', 'Test destination', '', '', '', '', 'phone')")
        }
        assertMigratedToCurrent { db ->
            assertEquals("Test allergy", db.preparationDao.medical()?.allergies)
            assertEquals(true, db.preparationDao.medical()?.attachToAlerts)
            assertEquals("Test destination", db.preparationDao.observePlan().first()?.safePlace)
            assertEquals(setOf("phone"), db.preparationDao.observePlan().first()?.checkedItems)
        }
    }

    @Test fun version6KeepsSafetyPlanAnswersWhenAddingTheGuidedBuilder() = runTest {
        createDatabase(6) { db ->
            db.execSQL("INSERT INTO safety_plan (id, safePlace, supportPeople, transport, dependents, notes, checkedItems) " +
                "VALUES ('me', 'Test destination', 'Test person', 'Test bus', 'Test pet', 'Test note', 'phone')")
        }
        assertMigratedToCurrent { db ->
            val plan = db.preparationDao.plan()!!
            assertEquals("Test destination", plan.safePlace)
            assertEquals("Test person", plan.supportPeople)
            assertEquals("Test bus", plan.transport)
            assertEquals("Test pet", plan.dependents)
            assertEquals("Test note", plan.notes)
            assertEquals(setOf("phone"), plan.checkedItems)
            assertEquals("", plan.warningSigns)
            assertEquals(0, plan.lastStep)
            assertEquals(false, plan.completed)
            assertEquals(emptyList<Any>(), db.preparationDao.planContacts())
        }
    }

    @Test
    fun `migration 7 to 8 SQL matches the exported version 8 schema`() {
        val expected = schema(8).entity("nearby_places").getString("createSql")
            .replace("\${TABLE_NAME}", "nearby_places")
        val recorder = RecordingDatabase()
        DealsDatabase.MIGRATION_7_8.migrate(recorder.proxy)
        assertEquals(listOf(expected), recorder.statements)
    }

    @Test fun version7KeepsTheSafetyPlanAndStartsWithNoSavedNearbySearch() = runTest {
        createDatabase(7) { db ->
            db.execSQL(
                "INSERT INTO safety_plan (id, safePlace, supportPeople, transport, dependents, notes, checkedItems, " +
                    "warningSigns, copingSteps, services, saferSteps, reasons, lastStep, completed) " +
                    "VALUES ('me', 'Test destination', '', '', '', '', '', '', '', 'Test service', '', '', 4, 1)",
            )
        }
        assertMigratedToCurrent { db ->
            val plan = db.preparationDao.plan()!!
            assertEquals("Test service", plan.services)
            assertEquals(4, plan.lastStep)
            assertEquals(emptyList<Any>(), db.nearbyPlaceDao.getAll())
            val row = NearbyPlaceEntity(
                id = "osm:node/1", category = NearbyCategory.POLICE, name = null, address = null, phone = "780-555-0142",
                latitude = 53.55, longitude = -113.49, position = 0, fetchedAt = 42L, source = "OpenStreetMap",
            )
            db.nearbyPlaceDao.replaceAll(listOf(row))
            assertEquals(listOf(row), db.nearbyPlaceDao.getAll())
        }
    }

    @Test
    fun `migration 9 to 10 SQL matches the exported version 10 schema`() {
        val expected = schema(10).entity("onboarding").getString("createSql")
            .replace("\${TABLE_NAME}", "onboarding")
        val recorder = RecordingDatabase()
        DealsDatabase.MIGRATION_9_10.migrate(recorder.proxy)
        assertEquals(listOf(expected), recorder.statements)
    }

    /** #56: an existing survivor keeps their answers and starts with no onboarding row, so setup decides on unlock. */
    @Test fun version9KeepsTheProfileAndStartsWithNoOnboardingProgress() = runTest {
        createDatabase(9) { db ->
            db.execSQL("INSERT INTO profile (id, situationSummary, documentsToGather, medicalInfo, sharedFields, emergencyAddress) VALUES ('me', 'private', 'Test documents', '', '', '')")
        }
        assertMigratedToCurrent { db ->
            assertEquals("Test documents", db.profileDao.get()?.documentsToGather)
            assertEquals(null, db.onboardingDao.get())
            db.onboardingDao.upsert(ca.weeklydeals.app.data.local.entity.OnboardingEntity(step = 2, checkedDocuments = setOf("id")))
            assertEquals(setOf("id"), db.onboardingDao.get()?.checkedDocuments)
        }
    }

    @Test fun productionVersion8KeepsNearbySearchAndAddsPrivateAddress() = runTest {
        createDatabase(8) { db ->
            db.execSQL("INSERT INTO nearby_places VALUES ('p1', 'POLICE', 'Station', NULL, NULL, 53.5, -113.5, 0, 42, 'OpenStreetMap')")
            db.execSQL("INSERT INTO profile VALUES ('me', 'private', '', 'medical', '')")
        }
        assertMigratedToCurrent { db ->
            assertEquals("Station", db.nearbyPlaceDao.getAll().single().name)
            assertEquals("medical", db.profileDao.get()?.medicalInfo)
            assertEquals("", db.profileDao.get()?.emergencyAddress)
            assertEquals(emptySet<String>(), db.profileDao.get()?.sharedFields)
        }
    }

    @Test fun story43Version8KeepsSharedAddressAndAddsNearbySearch() = runTest {
        createDatabase(8, legacyStory43 = true) { db ->
            db.execSQL("INSERT INTO profile (id, situationSummary, documentsToGather, medicalInfo, sharedFields, emergencyAddress) VALUES ('me', 'private', '', 'medical', 'emergencyAddress', 'Test address')")
        }
        assertMigratedToCurrent { db ->
            assertEquals("Test address", db.profileDao.get()?.emergencyAddress)
            assertEquals(setOf("emergencyAddress"), db.profileDao.get()?.sharedFields)
            assertEquals(emptyList<NearbyPlaceEntity>(), db.nearbyPlaceDao.getAll())
        }
    }

    @Test fun version9KeepsPersonalResourceWithUnknownHours() = runTest {
        createDatabase(9) { db ->
            db.execSQL("INSERT INTO resources (id, name, category, phone, open24h, source) VALUES ('personal', 'My hotline', 'HOTLINE', '7805550123', 0, 'USER')")
        }
        assertMigratedToCurrent { db ->
            val saved = db.resourceDao.get("personal")!!
            assertEquals("My hotline", saved.name)
            assertNull(saved.weeklyHours)
        }
    }

    @Test fun production10KeepsOnboardingProgress() = runTest {
        createDatabase(10) { db ->
            db.execSQL("INSERT INTO onboarding VALUES ('me', 2, 0, 1, 'id', 'Test notes')")
        }
        assertMigratedToCurrent { db ->
            assertEquals(2, db.onboardingDao.get()?.step)
            assertEquals("Test notes", db.onboardingDao.get()?.documentNotes)
        }
    }

    @Test fun story59Version10KeepsHoursAndAddsOnboarding() = runTest {
        createDatabase(10, legacyStory59 = true) { db ->
            db.execSQL("INSERT INTO resources (id, name, category, open24h, source, weeklyHours) VALUES ('r', 'Test', 'HOTLINE', 0, 'USER', '2 12:00-15:00')")
        }
        assertMigratedToCurrent { db ->
            assertEquals("2 12:00-15:00", db.resourceDao.get("r")?.weeklyHours)
            assertNull(db.onboardingDao.get())
        }
    }

    @Test
    fun `version 12 backfills hash chain in creation order`() = runTest {
        createDatabase(12) { db ->
            db.execSQL(
                "INSERT INTO notes (id, type, title, body, createdAt, updatedAt, shared) " +
                    "VALUES ('n2', 'SECURITY_EVENT', 'Second', 'Details', 2000, 2000, 0)",
            )
            db.execSQL(
                "INSERT INTO notes (id, type, title, body, createdAt, updatedAt, shared) " +
                    "VALUES ('n3', 'NOTE', 'Edited', 'Updated body', 3000, 4000, 0)",
            )
        }
        assertMigratedToCurrent { db ->
            val all = db.noteDao.getAllChronological()
            assertEquals(listOf("n1", "n2", "n3"), all.map { it.id })
            val result = NoteHashChain.verifyChain(all)
            assertEquals(ChainVerification.Intact(3, all.last().chainHash), result)
            assertEquals(NoteHashChain.GENESIS_HASH, all[0].previousChainHash)
            assertEquals(all[0].originalHash, all[1].previousChainHash)
            assertEquals(all[1].originalHash, all[2].previousChainHash)
            assertEquals(NoteHashChain.formatIso(4000), all[2].editedAtIso)
        }
    }

    private suspend fun assertMigratedToCurrent(extra: suspend (DealsDatabase) -> Unit = {}) {
        val db = Room.databaseBuilder(context, DealsDatabase::class.java, DB_NAME)
            .addMigrations(*DealsDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            // Opening runs the migrations and Room's schema validation.
            assertEquals(13, db.openHelper.writableDatabase.version)
            extra(db)
            assertEquals("kept", db.noteDao.get("n1")?.body)

            assertNull(db.lastLocationDao.get())
            val row = LastLocationEntity(latitude = 53.5, longitude = -113.5, accuracyMeters = 8.0, recordedAt = 42L)
            db.lastLocationDao.upsert(row)
            assertEquals(row, db.lastLocationDao.get())
        } finally {
            db.close()
        }
    }

    private fun createDatabase(version: Int, legacyPreparation: Boolean = false, legacyStory43: Boolean = false, legacyStory59: Boolean = false, seed: (SupportSQLiteDatabase) -> Unit = {}) {
        val exported = if (legacyPreparation) {
            JSONObject(javaClass.classLoader!!.getResourceAsStream("legacy-preparation-5.json")!!.bufferedReader().use { it.readText() }).getJSONObject("database")
        } else if (legacyStory43) {
            JSONObject(javaClass.classLoader!!.getResourceAsStream("story43-layout-8.json")!!.bufferedReader().use { it.readText() }).getJSONObject("database")
        } else if (legacyStory59) {
            JSONObject(javaClass.classLoader!!.getResourceAsStream("story59-layout-10.json")!!.bufferedReader().use { it.readText() }).getJSONObject("database")
        } else schema(version)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB_NAME)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = exported.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        entity.optJSONArray("indices")?.let { indices ->
                            for (j in 0 until indices.length()) {
                                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                            }
                        }
                    }
                    val setup = exported.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                    db.execSQL(
                        "INSERT INTO notes (id, type, title, body, createdAt, updatedAt, shared) " +
                            "VALUES ('n1', 'NOTE', '', 'kept', 1, 1, 0)",
                    )
                    seed(db)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { it.writableDatabase }
    }

    private fun schema(version: Int): JSONObject {
        val file = File("schemas/${DealsDatabase::class.java.name}/$version.json")
        return JSONObject(file.readText()).getJSONObject("database")
    }

    private fun JSONObject.entity(table: String): JSONObject {
        val entities = getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            if (entity.getString("tableName") == table) return entity
        }
        error("no $table in schema")
    }

    /** A [SupportSQLiteDatabase] that only records `execSQL` calls. */
    private class RecordingDatabase {
        val statements = mutableListOf<String>()
        val proxy: SupportSQLiteDatabase = java.lang.reflect.Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL") statements += args!![0] as String
            null
        } as SupportSQLiteDatabase
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
