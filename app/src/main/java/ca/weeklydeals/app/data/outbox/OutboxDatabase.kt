package ca.weeklydeals.app.data.outbox

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import ca.weeklydeals.app.data.outbox.dao.OutboxDao
import ca.weeklydeals.app.data.outbox.entity.OutboxItem
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Encrypted queue of uploads waiting for the network (design doc 3.3.4).
 *
 * The outbox holds the only copies of unsent SOS alerts and messages. Its key
 * is wrapped by the AndroidKeyStore alone (no PIN), because it must be
 * readable while the app is locked so queued alerts keep retrying in the
 * background. The file lives in `noBackupFilesDir`, is excluded from backups
 * and is deleted on uninstall.
 *
 * `exportSchema = false`: this is a short-lived queue that is never migrated
 * in place, so a second exported schema would only grow the review surface.
 */
@Database(entities = [OutboxItem::class], version = 1, exportSchema = false)
abstract class OutboxDatabase : RoomDatabase() {

    abstract val outboxDao: OutboxDao

    companion object {
        const val FILE_NAME = "outbox.db"

        /** Opens (creating if needed) the SQLCipher-encrypted outbox with [key]. */
        fun open(context: Context, key: ByteArray): OutboxDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(
                context.applicationContext,
                OutboxDatabase::class.java,
                FILE_NAME,
            )
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
        }
    }
}
