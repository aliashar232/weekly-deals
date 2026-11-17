package ca.weeklydeals.app.data.deals

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedPreferencesDealCacheTest {
    private val preferences = RuntimeEnvironment.getApplication()
        .getSharedPreferences("deal_cache_test", Context.MODE_PRIVATE)
    private val cache = SharedPreferencesDealCache(preferences)

    @Before
    fun clear() {
        preferences.edit().clear().commit()
    }

    @Test
    fun `empty cache reads as null`() {
        assertNull(cache.read())
    }

    @Test
    fun `written catalogue reads back unchanged`() {
        cache.write(DemoDeals.products)

        assertEquals(DemoDeals.products, cache.read())
    }

    @Test
    fun `old priced v1 cache is ignored and removed on the next write`() {
        preferences.edit()
            .putString("deal_catalog_v1", """[{"id":"milk","name":"Milk","unit":"1 L","category":"Dairy","priceCents":249}]""")
            .commit()

        assertNull(cache.read())
        cache.write(DemoDeals.products)
        assertFalse(preferences.contains("deal_catalog_v1"))
    }

    @Test
    fun `entries missing required fields are skipped`() {
        preferences.edit()
            .putString(
                "deal_catalog_v2",
                """[{"id":"B000000001","asin":"B000000001","name":"Kept","category":"Home"},""" +
                    """{"id":"B000000002","name":"No ASIN","category":"Home"}]""",
            )
            .commit()

        assertEquals(listOf("Kept"), cache.read()?.map { it.name })
    }
}
