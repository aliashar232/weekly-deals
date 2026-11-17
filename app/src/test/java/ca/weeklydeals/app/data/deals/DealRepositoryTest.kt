package ca.weeklydeals.app.data.deals

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    private fun deal(asin: String, name: String = "Item $asin", category: String = "Home") =
        GroceryDeal(asin, asin, name, "One size", category, "A test product.")

    @Test
    fun `live Firestore results refresh the cache`() = runTest {
        val cache = MemoryCache()
        val live = listOf(deal("B000000001"))
        val repository = DealRepository(DealSource { live }, cache)

        val result = repository.load()

        assertEquals(DealOrigin.LIVE, result.origin)
        assertEquals(live, result.deals)
        assertEquals(1, cache.writes)
        assertEquals(live, cache.value)
    }

    @Test
    fun `offline load serves the saved catalogue before demo data`() = runTest {
        val cached = listOf(deal("B000000002"))
        val repository = DealRepository(DealSource { error("offline") }, MemoryCache(cached))

        val result = repository.load()

        assertEquals(DealOrigin.CACHE, result.origin)
        assertEquals(cached, result.deals)
    }

    @Test
    fun `empty remote and cache use the bundled demo catalogue`() = runTest {
        val repository = DealRepository(DealSource { emptyList() }, MemoryCache())

        val result = repository.load()

        assertEquals(DealOrigin.DEMO, result.origin)
        assertEquals(DemoDeals.products, result.deals)
    }

    @Test
    fun `missing backend still shows the demo catalogue`() = runTest {
        val result = DealRepository(source = null, cache = MemoryCache()).load()

        assertEquals(DealOrigin.DEMO, result.origin)
    }

    @Test
    fun `deals without a valid ASIN, name or category are dropped before caching or display`() = runTest {
        val valid = deal("B000000003")
        val badAsin = deal("b00-short")
        val noName = deal("B000000004", name = " ")
        val noCategory = deal("B000000005", category = "")
        val cache = MemoryCache()
        val repository = DealRepository(DealSource { listOf(valid, badAsin, noName, noCategory) }, cache)

        val result = repository.load()

        assertEquals(listOf(valid), result.deals)
        assertEquals(listOf(valid), cache.value)
    }

    @Test
    fun `an invalid cached catalogue falls through to demo data`() = runTest {
        val repository = DealRepository(DealSource { emptyList() }, MemoryCache(listOf(deal("not-an-asin"))))

        assertEquals(DealOrigin.DEMO, repository.load().origin)
    }

    @Test
    fun `duplicate ids keep the first deal`() = runTest {
        val first = deal("B000000006", name = "First")
        val repository = DealRepository(DealSource { listOf(first, first.copy(name = "Second")) }, MemoryCache())

        assertEquals(listOf(first), repository.load().deals)
    }

    @Test
    fun `ASIN check accepts ten upper-case letters or digits only`() {
        assertTrue(isValidAsin("B0BS1QCFHX"))
        assertFalse(isValidAsin("b0bs1qcfhx"))
        assertFalse(isValidAsin("B0BS1QCFH"))
        assertFalse(isValidAsin("B0BS1QCFHX1"))
        assertFalse(isValidAsin("B0BS1-CFHX"))
    }

    @Test
    fun `bundled demo products all have valid ASINs and no duplicates`() {
        assertTrue(DemoDeals.products.all { isValidAsin(it.asin) && it.id == it.asin })
        assertEquals(DemoDeals.products.size, DemoDeals.products.map { it.id }.toSet().size)
    }
}
