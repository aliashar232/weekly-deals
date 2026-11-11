package ca.weeklydeals.app.data.cart

import ca.weeklydeals.app.data.deals.isValidAsin

/**
 * Plain, untagged Amazon.ca links for the cover checkout (backlog #55, design doc 3.2.2 as
 * proposed). There is no Associates tag: the team is not joining Amazon Associates.
 */
object AmazonLinks {
    private const val STORE = "https://www.amazon.ca"

    /**
     * One add-to-cart link for the whole cart, e.g.
     * `https://www.amazon.ca/gp/aws/cart/add.html?ASIN.1=B0BS1QCFHX&Quantity.1=2`.
     * Invalid ASINs are skipped and quantities kept between 1 and [CartRepository.MAX_QUANTITY];
     * null when nothing valid is left.
     */
    fun cart(lines: List<CartLine>): String? {
        val valid = lines
            .filter { isValidAsin(it.asin) && it.quantity > 0 }
            .distinctBy { it.asin }
            .take(CartRepository.MAX_LINES)
        if (valid.isEmpty()) return null
        val query = valid.mapIndexed { index, line ->
            val n = index + 1
            "ASIN.$n=${line.asin}&Quantity.$n=${line.quantity.coerceIn(1, CartRepository.MAX_QUANTITY)}"
        }.joinToString("&")
        return "$STORE/gp/aws/cart/add.html?$query"
    }

    /** The product's own page, the fallback if the cart link ever stops working. */
    fun product(asin: String): String? = if (isValidAsin(asin)) "$STORE/dp/$asin" else null
}
