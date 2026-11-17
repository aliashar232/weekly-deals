package ca.weeklydeals.app.ui.cover

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckoutNavigationTest {
    @Test
    fun `https pages load in the private browser, including a bank's verification page`() {
        assertTrue(CheckoutNavigation.allows("https://www.amazon.ca/ap/signin?openid.return_to=x"))
        assertTrue(CheckoutNavigation.allows("HTTPS://www.amazon.ca/gp/cart/view.html"))
        assertTrue(CheckoutNavigation.allows("https://secure.examplebank.ca/3ds"))
    }

    @Test
    fun `links that could open the Amazon app or another app are refused`() {
        listOf(
            "intent://www.amazon.ca/#Intent;package=com.amazon.mShop.android.shopping;end",
            "com.amazon.mobile.shopping://www.amazon.ca/products/B0BS1QCFHX",
            "amzn://apps/android?p=com.amazon.mShop.android.shopping",
            "market://details?id=com.amazon.mShop.android.shopping",
            "tel:5555550100",
            "mailto:someone@example.test",
            "sms:5555550100",
        ).forEach { assertFalse(it, CheckoutNavigation.allows(it)) }
    }

    @Test
    fun `plain http, local files and script urls are refused`() {
        listOf(
            "http://www.amazon.ca/",
            "file:///data/data/ca.weeklydeals.app/databases/deals.db",
            "content://ca.weeklydeals.app/anything",
            "javascript:alert(1)",
            "data:text/html,hello",
            "about:blank",
        ).forEach { assertFalse(it, CheckoutNavigation.allows(it)) }
    }

    @Test
    fun `malformed https links are refused`() {
        assertFalse(CheckoutNavigation.allows("https://"))
        assertFalse(CheckoutNavigation.allows("https:///path"))
        assertFalse(CheckoutNavigation.allows("https://user@evil.example/"))
    }
}
