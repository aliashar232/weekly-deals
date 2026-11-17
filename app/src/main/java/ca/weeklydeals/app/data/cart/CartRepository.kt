package ca.weeklydeals.app.data.cart

import ca.weeklydeals.app.data.deals.isValidAsin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class CartLine(val asin: String, val quantity: Int)

/** The cover app's cart (backlog #54). Lines come oldest first. */
interface CartRepository {
    val lines: Flow<List<CartLine>>

    /** Adds one of [asin]; false when the ASIN is invalid, the line is at [MAX_QUANTITY] or the cart is full. */
    suspend fun add(asin: String): Boolean

    /** Sets the quantity of a line already in the cart, capped at [MAX_QUANTITY]; zero or less removes it. */
    suspend fun setQuantity(asin: String, quantity: Int)

    suspend fun remove(asin: String)

    suspend fun clear()

    companion object {
        const val MAX_QUANTITY = 10
        const val MAX_LINES = 30
    }
}

class RoomCartRepository(
    private val dao: CartDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : CartRepository {
    // Read-then-write steps must not interleave, or two quick taps could both add a new line.
    private val writes = Mutex()

    override val lines: Flow<List<CartLine>> =
        dao.observeAll().map { items -> items.map { CartLine(it.asin, it.quantity) } }

    override suspend fun add(asin: String): Boolean = writes.withLock {
        if (!isValidAsin(asin)) return@withLock false
        val current = dao.get(asin)
        when {
            current != null && current.quantity >= CartRepository.MAX_QUANTITY -> false
            current != null -> {
                dao.upsert(current.copy(quantity = current.quantity + 1))
                true
            }
            dao.count() >= CartRepository.MAX_LINES -> false
            else -> {
                dao.upsert(CartItemEntity(asin, quantity = 1, addedAt = clock()))
                true
            }
        }
    }

    override suspend fun setQuantity(asin: String, quantity: Int) = writes.withLock {
        val current = dao.get(asin) ?: return@withLock
        if (quantity <= 0) {
            dao.delete(asin)
        } else {
            dao.upsert(current.copy(quantity = quantity.coerceAtMost(CartRepository.MAX_QUANTITY)))
        }
    }

    override suspend fun remove(asin: String) = writes.withLock { dao.delete(asin) }

    override suspend fun clear() = writes.withLock { dao.clear() }
}
