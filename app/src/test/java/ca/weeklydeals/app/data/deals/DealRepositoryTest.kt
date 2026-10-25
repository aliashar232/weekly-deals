package ca.weeklydeals.app.data.deals

import org.junit.Assert.assertEquals
import org.junit.Test

class DealRepositoryTest {
    private class MemoryCache(var value: List<GroceryDeal>? = null) : DealCache {
        var writes = 0
        override fun read(): List<GroceryDeal>? = value
        override fun write(deals: List<GroceryDeal>) {
            writes++
            value = deals
        }
    }

    @Test
    fun `live Firestore results refresh the cache`() = kotlinx.coroutines.test.runTest {
        val cache = MemoryCache()
        val live = listOf(GroceryDeal("apple", "Apples", "3 lb bag", "Produce", 399, 599))
        val repository = DealRepository(DealSource { live }, cache)

        val result = repository.load()

        assertEquals(DealOrigin.LIVE, result.origin)
        assertEquals(live, result.deals)
        assertEquals(1, cache.writes)
        assertEquals(live, cache.value)
    }

    @Test
    fun `offline load serves the saved catalogue before demo data`() = kotlinx.coroutines.test.runTest {
        val cached = listOf(GroceryDeal("milk", "Milk", "1 L", "Dairy", 249, 349))
        val repository = DealRepository(DealSource { error("offline") }, MemoryCache(cached))

        val result = repository.load()

        assertEquals(DealOrigin.CACHE, result.origin)
        assertEquals(cached, result.deals)
    }

    @Test
    fun `empty remote and cache use the bundled demo catalogue`() = kotlinx.coroutines.test.runTest {
        val repository = DealRepository(DealSource { emptyList() }, MemoryCache())

        val result = repository.load()

        assertEquals(DealOrigin.DEMO, result.origin)
        assertEquals(DemoDeals.products, result.deals)
    }

    @Test
    fun `invalid deals are ignored before caching or display`() = kotlinx.coroutines.test.runTest {
        val valid = GroceryDeal("bread", "Bread", "loaf", "Bakery", 199, 299)
        val invalid = GroceryDeal("bad", "Bad", "unit", "Dairy", 400, 300)
        val repository = DealRepository(DealSource { listOf(valid, invalid) }, MemoryCache())

        val result = repository.load()

        assertEquals(listOf(valid), result.deals)
    }
}
