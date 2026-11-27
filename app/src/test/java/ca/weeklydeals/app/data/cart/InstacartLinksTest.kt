package ca.weeklydeals.app.data.cart

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InstacartLinksTest {
    @Test
    fun bodyHasNamesQuantitiesAndNeutralTitle() {
        val body = JSONObject(InstacartLinks.requestBody(listOf(InstacartItem("Milk", 2), InstacartItem("Eggs", 1)))!!)
        assertEquals("Weekly basket", body.getString("title"))
        assertEquals("shopping_list", body.getString("link_type"))
        val items = body.getJSONArray("line_items")
        assertEquals(2, items.length())
        val first = items.getJSONObject(0)
        assertEquals("Milk", first.getString("name"))
        val firstMeasurement = first.getJSONArray("line_item_measurements").getJSONObject(0)
        assertEquals(2, firstMeasurement.getInt("quantity"))
        assertEquals("each", firstMeasurement.getString("unit"))
    }

    @Test
    fun bodySkipsEmptyNamesAndBadQuantitiesAndCaps() {
        assertNull(InstacartLinks.requestBody(emptyList()))
        assertNull(InstacartLinks.requestBody(listOf(InstacartItem("  ", 1), InstacartItem("Milk", 0))))
        val many = (1..CartRepository.MAX_LINES + 5).map { InstacartItem("Item $it", 1) }
        val items = JSONObject(InstacartLinks.requestBody(many)!!).getJSONArray("line_items")
        assertEquals(CartRepository.MAX_LINES, items.length())
        val big = JSONObject(InstacartLinks.requestBody(listOf(InstacartItem("Milk", 9999)))!!)
        assertEquals(
            CartRepository.MAX_QUANTITY,
            big.getJSONArray("line_items").getJSONObject(0)
                .getJSONArray("line_item_measurements").getJSONObject(0).getInt("quantity"),
        )
        val long = JSONObject(InstacartLinks.requestBody(listOf(InstacartItem("x".repeat(500), 1)))!!)
        assertEquals(InstacartLinks.MAX_NAME_LENGTH, long.getJSONArray("line_items").getJSONObject(0).getString("name").length)
    }

    @Test
    fun parsesUrlOnlyWhenHttps() {
        assertEquals("https://x.instacart.com/a", InstacartLinks.parseUrl("""{"products_link_url":"https://x.instacart.com/a"}"""))
        assertNull(InstacartLinks.parseUrl("""{"products_link_url":"http://x.com"}"""))
        assertNull(InstacartLinks.parseUrl("""{"other":1}"""))
        assertNull(InstacartLinks.parseUrl("not json"))
    }

    @Test
    fun noKeyMeansNoCall() = runTest {
        var called = false
        val links = InstacartLinks("", post = { _, _, _ -> called = true; null })
        assertFalse(links.isConfigured)
        assertNull(links.shoppingListUrl(listOf(InstacartItem("Milk", 1))))
        assertFalse(called)
    }

    @Test
    fun successSendsBearerKeyToProductsLink() = runTest {
        var seenUrl = ""
        var seenKey = ""
        val links = InstacartLinks("k123", InstacartLinks.DEVELOPMENT_HOST, post = { url, key, _ ->
            seenUrl = url; seenKey = key
            """{"products_link_url":"https://x.instacart.com/ok"}"""
        })
        assertTrue(links.isConfigured)
        assertEquals("https://x.instacart.com/ok", links.shoppingListUrl(listOf(InstacartItem("Milk", 1))))
        assertEquals("https://connect.dev.instacart.tools/idp/v1/products/products_link", seenUrl)
        assertEquals("k123", seenKey)
    }

    @Test
    fun failuresReturnNull() = runTest {
        val throwing = InstacartLinks("k", post = { _, _, _ -> throw java.io.IOException("down") })
        assertNull(throwing.shoppingListUrl(listOf(InstacartItem("Milk", 1))))
        val failed = InstacartLinks("k", post = { _, _, _ -> null })
        assertNull(failed.shoppingListUrl(listOf(InstacartItem("Milk", 1))))
        val ok = InstacartLinks("k", post = { _, _, _ -> "{}" })
        assertNull(ok.shoppingListUrl(emptyList()))
    }
}
