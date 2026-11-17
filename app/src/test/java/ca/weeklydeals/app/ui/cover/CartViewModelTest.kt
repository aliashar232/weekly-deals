package ca.weeklydeals.app.ui.cover

import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import ca.weeklydeals.app.data.cart.CartLine
import ca.weeklydeals.app.data.cart.CartRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CartViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()

    /** In-memory cart with the same rules as the Room one, minus persistence. */
    private class FakeCart(var failWrites: Boolean = false) : CartRepository {
        val state = MutableStateFlow<List<CartLine>>(emptyList())
        override val lines: Flow<List<CartLine>> = state

        override suspend fun add(asin: String): Boolean {
            if (failWrites) error("disk full")
            val current = state.value.firstOrNull { it.asin == asin }
            state.value = if (current == null) state.value + CartLine(asin, 1)
            else state.value.map { if (it.asin == asin) it.copy(quantity = it.quantity + 1) else it }
            return true
        }

        override suspend fun setQuantity(asin: String, quantity: Int) {
            if (failWrites) error("disk full")
            state.value = if (quantity <= 0) state.value.filterNot { it.asin == asin }
            else state.value.map { if (it.asin == asin) it.copy(quantity = quantity) else it }
        }

        override suspend fun remove(asin: String) {
            if (failWrites) error("disk full")
            state.value = state.value.filterNot { it.asin == asin }
        }

        override suspend fun clear() {
            state.value = emptyList()
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun model(repository: CartRepository) = CartViewModel(repository).also { store.put("cart", it) }

    @Test
    fun `quantities follow the cart in order`() = runTest {
        val cart = FakeCart()
        val model = model(cart)

        model.quantities.test {
            assertEquals(emptyMap<String, Int>(), awaitItem())
            model.add("B000000002")
            assertEquals(mapOf("B000000002" to 1), awaitItem())
            model.add("B000000001")
            model.add("B000000002")
            advanceUntilIdle()
            val latest = expectMostRecentItem()
            assertEquals(mapOf("B000000002" to 2, "B000000001" to 1), latest)
            assertEquals(listOf("B000000002", "B000000001"), latest.keys.toList())
        }
    }

    @Test
    fun `decrease lowers the quantity and removes the line at zero`() = runTest {
        val cart = FakeCart().apply { state.value = listOf(CartLine("B000000001", 2)) }
        val model = model(cart)

        model.quantities.test {
            advanceUntilIdle()
            assertEquals(mapOf("B000000001" to 2), expectMostRecentItem())
            model.decrease("B000000001")
            assertEquals(mapOf("B000000001" to 1), awaitItem())
            model.decrease("B000000001")
            assertEquals(emptyMap<String, Int>(), awaitItem())
        }
    }

    @Test
    fun `decrease on a product not in the cart does nothing`() = runTest {
        val cart = FakeCart()
        val model = model(cart)

        model.quantities.test {
            awaitItem()
            model.decrease("B000000001")
            advanceUntilIdle()
            expectNoEvents()
        }
        assertEquals(emptyList<CartLine>(), cart.state.value)
    }

    @Test
    fun `remove drops the whole line`() = runTest {
        val cart = FakeCart().apply { state.value = listOf(CartLine("B000000001", 3), CartLine("B000000002", 1)) }
        val model = model(cart)

        model.quantities.test {
            advanceUntilIdle()
            expectMostRecentItem()
            model.remove("B000000001")
            assertEquals(mapOf("B000000002" to 1), awaitItem())
        }
    }

    @Test
    fun `write failures leave the cart as it was without crashing`() = runTest {
        val cart = FakeCart(failWrites = true).apply { state.value = listOf(CartLine("B000000001", 1)) }
        val model = model(cart)

        model.quantities.test {
            advanceUntilIdle()
            assertEquals(mapOf("B000000001" to 1), expectMostRecentItem())
            model.add("B000000002")
            model.decrease("B000000001")
            model.remove("B000000001")
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun `a storage read failure shows an empty cart`() = runTest {
        val broken = object : CartRepository by FakeCart() {
            override val lines: Flow<List<CartLine>> = flow { error("database unavailable") }
        }
        val model = model(broken)

        model.quantities.test {
            assertEquals(emptyMap<String, Int>(), awaitItem())
            advanceUntilIdle()
            expectNoEvents()
        }
    }
}
