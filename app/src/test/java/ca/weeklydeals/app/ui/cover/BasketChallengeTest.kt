package ca.weeklydeals.app.ui.cover

import org.junit.Assert.*
import org.junit.Test

class BasketChallengeTest {
    @Test fun priceUsesQuantityAndIntegerCents() {
        val counts = MutableList(pantry.size) { 0 }
        counts[0] = 3
        counts[1] = 2
        assertEquals(2075, basketTotal(counts))
        val saved = counts.toList()
        counts[0] = 0
        assertEquals(2075, basketTotal(saved))
        assertEquals(650, basketTotal(counts))
    }

    @Test fun rescueMinimizesSwapsAndHonoursPins() {
        val counts = listOf(2, 0, 3, 0, 0, 0, 0, 0)
        val total = basketTotal(counts)
        assertEquals(listOf(2), rescueBasket(counts, total - 400, emptySet())!!.map { it.from })
        assertNull(rescueBasket(counts, total - 400, setOf(2)))
        assertEquals(2, rescueBasket(counts, total - 600, emptySet())!!.size)
        assertEquals(2, recipePacks(75, 7, 500))
    }

    @Test fun roomSplitsConserveEveryCent() {
        assertEquals(mapOf("a" to 134,"b" to 133,"c" to 133), splitCents(400,listOf("b","c","a")))
        assertTrue(splitCents(400, emptyList()).isEmpty())
    }
    @Test fun shelfAcceptsPrintedAndManualCodesOnly() {
        assertEquals("BOX" to 2, shelfLabel("WDS1:BOX-3"))
        assertEquals("PRICE" to 1, shelfLabel("price-2"))
        assertNull(shelfLabel("WDR1:1"))
        assertNull(shelfLabel("BOX-4"))
    }

    @Test fun comparesUnroundedUnitPricesAndTies() {
        val a = PantryPack("A", 500, 500, "oats")
        assertEquals(0, comparePacks(a, a.copy(grams = 250, cents = 250)))
        assertTrue(comparePacks(a, a.copy(grams = 501)) > 0)
    }
}
