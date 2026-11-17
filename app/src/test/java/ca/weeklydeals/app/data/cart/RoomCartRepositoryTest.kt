package ca.weeklydeals.app.data.cart

import androidx.room.Room
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomCartRepositoryTest {
    private lateinit var db: CoverDatabase
    private lateinit var repository: RoomCartRepository
    private var now = 1_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), CoverDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomCartRepository(db.cartDao) { now++ }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun lines() = repository.lines.first()

    private fun asin(index: Int) = "B" + index.toString().padStart(9, '0')

    @Test
    fun `adding a new product creates a line of one, and again adds one more`() = runTest {
        assertTrue(repository.add("B0BS1QCFHX"))
        assertTrue(repository.add("B0BS1QCFHX"))

        assertEquals(listOf(CartLine("B0BS1QCFHX", 2)), lines())
    }

    @Test
    fun `lines come back oldest first`() = runTest {
        repository.add(asin(2))
        repository.add(asin(1))
        repository.add(asin(2))

        assertEquals(listOf(asin(2), asin(1)), lines().map { it.asin })
    }

    @Test
    fun `invalid ASINs are refused`() = runTest {
        assertFalse(repository.add("not-an-asin"))
        assertFalse(repository.add("b0bs1qcfhx"))

        assertEquals(emptyList<CartLine>(), lines())
    }

    @Test
    fun `a line stops at the maximum quantity`() = runTest {
        repeat(CartRepository.MAX_QUANTITY) { assertTrue(repository.add(asin(1))) }

        assertFalse(repository.add(asin(1)))
        assertEquals(CartRepository.MAX_QUANTITY, lines().single().quantity)
    }

    @Test
    fun `a full cart refuses new products but still adds to existing lines`() = runTest {
        repeat(CartRepository.MAX_LINES) { assertTrue(repository.add(asin(it))) }

        assertFalse(repository.add(asin(CartRepository.MAX_LINES)))
        assertTrue(repository.add(asin(0)))
        assertEquals(CartRepository.MAX_LINES, lines().size)
    }

    @Test
    fun `setting a quantity caps it, keeps the line's place and zero removes it`() = runTest {
        repository.add(asin(1))
        repository.add(asin(2))

        repository.setQuantity(asin(1), 99)
        assertEquals(listOf(CartLine(asin(1), CartRepository.MAX_QUANTITY), CartLine(asin(2), 1)), lines())

        repository.setQuantity(asin(1), 0)
        assertEquals(listOf(CartLine(asin(2), 1)), lines())
    }

    @Test
    fun `setting a quantity for a product not in the cart does nothing`() = runTest {
        repository.setQuantity(asin(1), 3)

        assertEquals(emptyList<CartLine>(), lines())
    }

    @Test
    fun `remove and clear empty the cart`() = runTest {
        repository.add(asin(1))
        repository.add(asin(2))

        repository.remove(asin(1))
        assertEquals(listOf(asin(2)), lines().map { it.asin })
        repository.clear()
        assertEquals(emptyList<CartLine>(), lines())
    }

    @Test
    fun `lines flow emits each change`() = runTest {
        repository.lines.test {
            assertEquals(emptyList<CartLine>(), awaitItem())
            repository.add(asin(1))
            assertEquals(listOf(CartLine(asin(1), 1)), awaitItem())
            repository.remove(asin(1))
            assertEquals(emptyList<CartLine>(), awaitItem())
        }
    }
}
