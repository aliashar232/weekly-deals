package ca.weeklydeals.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ca.weeklydeals.app.data.local.dao.ChatTurnDao
import ca.weeklydeals.app.data.local.dao.ContactDao
import ca.weeklydeals.app.data.local.dao.ConversationDao
import ca.weeklydeals.app.data.local.dao.DocumentDao
import ca.weeklydeals.app.data.local.dao.DocumentKeysetDao
import ca.weeklydeals.app.data.local.dao.LastLocationDao
import ca.weeklydeals.app.data.local.dao.MessageDao
import ca.weeklydeals.app.data.local.dao.NoteDao
import ca.weeklydeals.app.data.local.dao.ProfileDao
import ca.weeklydeals.app.data.local.dao.ResourceDao
import ca.weeklydeals.app.data.local.dao.UnlockAttemptDao
import ca.weeklydeals.app.data.local.entity.ChatTurnEntity
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.local.entity.ConversationEntity
import ca.weeklydeals.app.data.local.entity.DocumentEntity
import ca.weeklydeals.app.data.local.entity.DocumentKeysetEntity
import ca.weeklydeals.app.data.local.entity.LastLocationEntity
import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NotePhotoEntity
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import ca.weeklydeals.app.data.local.entity.ResourceEntity
import ca.weeklydeals.app.data.local.entity.UnlockAttemptEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * The survivor's private local store (design doc 3.3.3.c / 3.3.4).
 *
 * The file [FILE_NAME] is encrypted with SQLCipher using the database key unwrapped from the
 * user's Privacy PIN by `KeyManager`, and is excluded from cloud backup and device transfer
 * (see `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml`).
 */
@Database(
    entities = [
        ProfileEntity::class,
        ContactEntity::class,
        NoteEntity::class,
        NotePhotoEntity::class,
        DocumentEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        ResourceEntity::class,
        ChatTurnEntity::class,
        UnlockAttemptEntity::class,
        DocumentKeysetEntity::class,
        ca.weeklydeals.app.data.local.entity.DeletedConversationEntity::class,
        LastLocationEntity::class,
        ca.weeklydeals.app.data.local.entity.MedicalInfoEntity::class,
        ca.weeklydeals.app.data.local.entity.SafetyPlanEntity::class,
        ca.weeklydeals.app.data.local.entity.SafetyPlanContactEntity::class,
        ca.weeklydeals.app.data.local.entity.NearbyPlaceEntity::class,
        ca.weeklydeals.app.data.local.entity.OnboardingEntity::class,
    ],
    version = 13,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class DealsDatabase : RoomDatabase() {
    abstract val preparationDao: ca.weeklydeals.app.data.local.dao.PreparationDao
    abstract val profileDao: ProfileDao
    abstract val contactDao: ContactDao
    abstract val noteDao: NoteDao
    abstract val documentDao: DocumentDao
    abstract val conversationDao: ConversationDao
    abstract val messageDao: MessageDao
    abstract val resourceDao: ResourceDao
    abstract val chatTurnDao: ChatTurnDao
    abstract val unlockAttemptDao: UnlockAttemptDao
    abstract val documentKeysetDao: DocumentKeysetDao
    abstract val lastLocationDao: LastLocationDao
    abstract val nearbyPlaceDao: ca.weeklydeals.app.data.local.dao.NearbyPlaceDao
    abstract val onboardingDao: ca.weeklydeals.app.data.local.dao.OnboardingDao

    companion object {
        /** Version 2 adds the documents `sensitive` flag and `deleted_conversations` (#20, #24). */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN sensitive INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS deleted_conversations (id TEXT NOT NULL PRIMARY KEY)")
            }
        }

        /** Version 3 adds the single-row `last_location` table (backlog 3.3). */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `last_location` (`id` INTEGER NOT NULL, " +
                        "`latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                        "`accuracyMeters` REAL NOT NULL, `recordedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        /** Version 4 stores note photos inside the SQLCipher-protected private database. */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `note_photos` (`id` TEXT NOT NULL, " +
                        "`noteId` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `bytes` BLOB NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`noteId`) REFERENCES `notes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_photos_noteId` ON `note_photos` (`noteId`)")
            }
        }

        /** Version 5 adds `messages.expiresAt` for disappearing messages (#18). */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `expiresAt` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_expiresAt` ON `messages` (`expiresAt`)")
            }
        }

        /** Accept either historical v5: Production message expiry or Japesh preparation tables. */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val hasExpiry = db.query("PRAGMA table_info(`messages`)").use { cursor ->
                    val name = cursor.getColumnIndexOrThrow("name")
                    var found = false
                    while (cursor.moveToNext()) if (cursor.getString(name) == "expiresAt") found = true
                    found
                }
                if (!hasExpiry) db.execSQL("ALTER TABLE `messages` ADD COLUMN `expiresAt` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_expiresAt` ON `messages` (`expiresAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `medical_info` (`id` TEXT NOT NULL, `allergies` TEXT NOT NULL, `conditions` TEXT NOT NULL, `medications` TEXT NOT NULL, `notes` TEXT NOT NULL, `attachToAlerts` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `safety_plan` (`id` TEXT NOT NULL, `safePlace` TEXT NOT NULL, `supportPeople` TEXT NOT NULL, `transport` TEXT NOT NULL, `dependents` TEXT NOT NULL, `notes` TEXT NOT NULL, `checkedItems` TEXT NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        /** The guided Safety Plan (#52): existing answers stay in their columns, the rest start empty. */
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("warningSigns", "copingSteps", "services", "saferSteps", "reasons").forEach {
                    db.execSQL("ALTER TABLE `safety_plan` ADD COLUMN `$it` TEXT NOT NULL DEFAULT ''")
                }
                db.execSQL("ALTER TABLE `safety_plan` ADD COLUMN `lastStep` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `safety_plan` ADD COLUMN `completed` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `safety_plan_contacts` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`phone` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        /** Version 8 caches the last Nearby services search (backlog 48.4); it starts empty. */
        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `nearby_places` (`id` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                        "`name` TEXT, `address` TEXT, `phone` TEXT, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                        "`position` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL, `source` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        /** Both shipped v8 layouts converge here without replacing any existing rows. */
        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_7_8.migrate(db)
                val hasAddress = db.query("PRAGMA table_info(profile)").use { columns ->
                    val nameIndex = columns.getColumnIndexOrThrow("name")
                    var found = false
                    while (columns.moveToNext()) {
                        if (columns.getString(nameIndex) == "emergencyAddress") found = true
                    }
                    found
                }
                if (!hasAddress) {
                    db.execSQL("ALTER TABLE profile ADD COLUMN emergencyAddress TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        /** Version 10 tracks staged onboarding (#56); it starts empty, so setup decides on first unlock. */
        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `onboarding` (`id` TEXT NOT NULL, `step` INTEGER NOT NULL, " +
                        "`finished` INTEGER NOT NULL, `savedForLater` INTEGER NOT NULL, `checkedDocuments` TEXT NOT NULL, " +
                        "`documentNotes` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        /** Both version 10 layouts converge without rewriting any rows. */
        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_9_10.migrate(db)
                val hasHours = db.query("PRAGMA table_info(resources)").use { cursor ->
                    val name = cursor.getColumnIndexOrThrow("name")
                    var found = false
                    while (cursor.moveToNext()) if (cursor.getString(name) == "weeklyHours") found = true
                    found
                }
                if (!hasHours) db.execSQL("ALTER TABLE resources ADD COLUMN weeklyHours TEXT")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE resources ADD COLUMN privateReminder TEXT")
                db.execSQL("ALTER TABLE resources ADD COLUMN savedAt INTEGER")
            }
        }

        /** Version 13 adds the tamper-evident hash chain columns to `notes` (#93) and backfills existing rows. */
        val MIGRATION_12_13: Migration = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `createdAtIso` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `previousChainHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `originalHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `chainHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `editedAtIso` TEXT")
                var prevHash = NoteHashChain.GENESIS_HASH
                val updates = mutableListOf<Array<Any?>>()
                db.query("SELECT id, type, title, body, createdAt, updatedAt FROM notes ORDER BY createdAt ASC, id ASC").use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow("id")
                    val typeIdx = cursor.getColumnIndexOrThrow("type")
                    val titleIdx = cursor.getColumnIndexOrThrow("title")
                    val bodyIdx = cursor.getColumnIndexOrThrow("body")
                    val createdIdx = cursor.getColumnIndexOrThrow("createdAt")
                    val updatedIdx = cursor.getColumnIndexOrThrow("updatedAt")
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(idIdx)
                        val type = cursor.getString(typeIdx)
                        val title = cursor.getString(titleIdx)
                        val body = cursor.getString(bodyIdx)
                        val createdAt = cursor.getLong(createdIdx)
                        val updatedAt = cursor.getLong(updatedIdx)
                        val createdAtIso = NoteHashChain.formatIso(createdAt)
                        val canonical = NoteHashChain.canonicalContent(type, title, body)
                        val originalHash = NoteHashChain.computeHash(createdAtIso, prevHash, canonical)
                        val editedAtIso = if (updatedAt > createdAt) NoteHashChain.formatIso(updatedAt) else null
                        val chainHash = if (editedAtIso != null) {
                            NoteHashChain.computeHash(editedAtIso, originalHash, canonical)
                        } else {
                            originalHash
                        }
                        updates += arrayOf(createdAtIso, prevHash, originalHash, chainHash, editedAtIso, id)
                        prevHash = originalHash
                    }
                }
                updates.forEach { args ->
                    db.execSQL(
                        "UPDATE notes SET createdAtIso = ?, previousChainHash = ?, originalHash = ?, chainHash = ?, editedAtIso = ? WHERE id = ?",
                        args,
                    )
                }
            }
        }

        /** Every migration, in order; [open] and the migration tests share this list. */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
        )

        /**
         * Overwrites deleted rows instead of leaving them in free pages, where anyone with the
         * key could recover an expired message (#18) or other deleted evidence.
         */
        val SECURE_DELETE: RoomDatabase.Callback = object : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
            }
        }

        const val FILE_NAME = "deals.db"

        /** The trusted person's store (#10): same schema, Keystore-only key (`TrustedVaultKeyStore`). */
        const val TRUSTED_FILE_NAME = "trusted.db"

        /**
         * Opens the encrypted database with the raw 32-byte [key] and immediately performs the
         * SQLCipher handshake, so a wrong key fails here instead of silently creating a fresh
         * database nobody can read. Room would otherwise defer the open until the first query,
         * long after the caller had zero-filled [key].
         *
         * The handshake is blocking: call this off the main thread. [key] is not copied, so the
         * caller keeps ownership and must not modify it until [close]. [fileName] selects the
         * survivor's [FILE_NAME] (default) or the trusted person's [TRUSTED_FILE_NAME].
         */
        fun open(context: Context, key: ByteArray, fileName: String = FILE_NAME): DealsDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, DealsDatabase::class.java, fileName)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .addMigrations(*ALL_MIGRATIONS)
                .addCallback(SECURE_DELETE)
                .build()
                .also { it.openHelper.writableDatabase }
        }

        /**
         * The decoy space's store (story 92): the same schema in plain in-memory SQLite. Nothing is ever
         * written to disk, it holds only decoy rows, and closing it throws everything away.
         */
        fun openInMemory(context: Context): DealsDatabase =
            Room.inMemoryDatabaseBuilder(context, DealsDatabase::class.java)
                .build()
                .also { it.openHelper.writableDatabase }
    }
}
