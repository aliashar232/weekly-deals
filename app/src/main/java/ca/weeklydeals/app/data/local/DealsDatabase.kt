package ca.weeklydeals.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import ca.weeklydeals.app.data.local.dao.ChatTurnDao
import ca.weeklydeals.app.data.local.dao.ContactDao
import ca.weeklydeals.app.data.local.dao.ConversationDao
import ca.weeklydeals.app.data.local.dao.DocumentDao
import ca.weeklydeals.app.data.local.dao.DocumentKeysetDao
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
import ca.weeklydeals.app.data.local.entity.MessageEntity
import ca.weeklydeals.app.data.local.entity.NoteEntity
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
        DocumentEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        ResourceEntity::class,
        ChatTurnEntity::class,
        UnlockAttemptEntity::class,
        DocumentKeysetEntity::class,
        ca.weeklydeals.app.data.local.entity.DeletedConversationEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class DealsDatabase : RoomDatabase() {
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

    companion object {
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN sensitive INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS deleted_conversations (id TEXT NOT NULL PRIMARY KEY)")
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
                .addMigrations(MIGRATION_1_2)
                .build()
                .also { it.openHelper.writableDatabase }
        }
    }
}
