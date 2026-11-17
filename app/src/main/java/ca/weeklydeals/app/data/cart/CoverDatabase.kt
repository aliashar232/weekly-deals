package ca.weeklydeals.app.data.cart

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One product in the cover app's cart: an Amazon product ID and how many (backlog #54). */
@Entity(tableName = "cart_items")
data class CartItemEntity(
    @PrimaryKey val asin: String,
    val quantity: Int,
    val addedAt: Long,
)

@Dao
interface CartDao {
    @Query("SELECT * FROM cart_items ORDER BY addedAt, asin")
    fun observeAll(): Flow<List<CartItemEntity>>

    @Query("SELECT * FROM cart_items WHERE asin = :asin")
    suspend fun get(asin: String): CartItemEntity?

    @Query("SELECT COUNT(*) FROM cart_items")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(item: CartItemEntity)

    @Query("DELETE FROM cart_items WHERE asin = :asin")
    suspend fun delete(asin: String)

    @Query("DELETE FROM cart_items")
    suspend fun clear()
}

/**
 * The cover app's own small store (design doc 3.2.2 and 3.2.7 as proposed for the Amazon
 * checkout). It must work before the survivor unlocks, so it is deliberately separate from the
 * encrypted [ca.weeklydeals.app.data.local.DealsDatabase]. It holds only product IDs and
 * quantities, never personal data, and Data Erase leaves it in place, like the public deal
 * cache, so the cover still looks used.
 */
@Database(entities = [CartItemEntity::class], version = 1, exportSchema = true)
abstract class CoverDatabase : RoomDatabase() {
    abstract val cartDao: CartDao

    companion object {
        const val FILE_NAME = "cover.db"

        fun open(context: Context): CoverDatabase =
            Room.databaseBuilder(context.applicationContext, CoverDatabase::class.java, FILE_NAME).build()
    }
}
