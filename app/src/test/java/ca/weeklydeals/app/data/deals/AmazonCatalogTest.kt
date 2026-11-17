package ca.weeklydeals.app.data.deals

import org.junit.Assert.*
import org.junit.Test

class AmazonCatalogTest {
    @Test fun bundledCatalogHasTwelveDistinctProductsInEachOfSixCategories() {
        val products = DemoDeals.products
        assertEquals(72, products.size)
        assertEquals(72, products.map { it.asin }.distinct().size)
        assertEquals(6, products.groupBy { it.category }.size)
        products.groupBy { it.category }.values.forEach { assertEquals(12, it.size) }
        products.forEach {
            assertTrue(isValidAsin(it.asin))
            assertTrue(isAmazonImageUrl(it.imageUrl))
            assertTrue(it.sampleDiscountPercent in 5..80)
            assertTrue(it.name.length in 1..120)
        }
    }

    @Test fun photoRequestsAreRestrictedToPublicAmazonImageHosts() {
        assertTrue(isAmazonImageUrl("https://m.media-amazon.com/images/I/51rpbVmi9XL._SL600_.jpg"))
        listOf(
            "http://m.media-amazon.com/images/I/test.jpg", "file:///private/photo.jpg",
            "https://m.media-amazon.com.evil.test/images/I/test.jpg",
            "https://token@m.media-amazon.com/images/I/test.jpg",
            "https://127.0.0.1/images/I/test.jpg", "https://m.media-amazon.com/private/test.jpg",
            "https://m.media-amazon.com/images/I/test.jpg?token=private", "",
        ).forEach { assertFalse(it, isAmazonImageUrl(it)) }
    }
}
