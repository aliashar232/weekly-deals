package ca.weeklydeals.app.data.cart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmazonLinksTest {
    private fun asin(index: Int) = "B" + index.toString().padStart(9, '0')

    @Test
    fun `the cart becomes one untagged add-to-cart link in cart order`() {
        val link = AmazonLinks.cart(listOf(CartLine("B0BS1QCFHX", 2), CartLine("B08D6J85L8", 1)))

        assertEquals(
            "https://www.amazon.ca/gp/aws/cart/add.html?ASIN.1=B0BS1QCFHX&Quantity.1=2&ASIN.2=B08D6J85L8&Quantity.2=1",
            link,
        )
    }

    @Test
    fun `invalid ASINs, empty lines and duplicates are skipped and numbering stays continuous`() {
        val link = AmazonLinks.cart(
            listOf(
                CartLine("not-an-asin", 1),
                CartLine(asin(1), 0),
                CartLine(asin(2), 3),
                CartLine(asin(2), 5),
                CartLine(asin(3), 1),
            ),
        )

        assertEquals(
            "https://www.amazon.ca/gp/aws/cart/add.html?ASIN.1=${asin(2)}&Quantity.1=3&ASIN.2=${asin(3)}&Quantity.2=1",
            link,
        )
    }

    @Test
    fun `quantities are capped at the cart maximum`() {
        val link = AmazonLinks.cart(listOf(CartLine(asin(1), 99)))

        assertEquals(
            "https://www.amazon.ca/gp/aws/cart/add.html?ASIN.1=${asin(1)}&Quantity.1=${CartRepository.MAX_QUANTITY}",
            link,
        )
    }

    @Test
    fun `at most the cart's line limit goes into the link`() {
        val link = AmazonLinks.cart((1..40).map { CartLine(asin(it), 1) })!!

        assertEquals(CartRepository.MAX_LINES, Regex("ASIN\\.\\d+=").findAll(link).count())
    }

    @Test
    fun `an empty or all-invalid cart has no link`() {
        assertNull(AmazonLinks.cart(emptyList()))
        assertNull(AmazonLinks.cart(listOf(CartLine("bad", 1))))
    }

    @Test
    fun `product links open the product page, or nothing for a bad ASIN`() {
        assertEquals("https://www.amazon.ca/dp/B0CSDVLYVS", AmazonLinks.product("B0CSDVLYVS"))
        assertNull(AmazonLinks.product("B0CSDVLYVS/../../evil"))
    }
}
