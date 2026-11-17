package ca.weeklydeals.app.data.deals

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/** Deals are public catalogue data, so this small cache is safe to keep outside the private vault. */
class SharedPreferencesDealCache(private val preferences: SharedPreferences) : DealCache {
    override fun read(): List<GroceryDeal>? {
        val encoded = preferences.getString(CACHE_KEY, null) ?: return null
        val json = JSONArray(encoded)
        return buildList {
            for (index in 0 until json.length()) {
                val item = json.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val asin = item.optString("asin")
                val name = item.optString("name")
                val category = item.optString("category")
                if (id.isBlank() || asin.isBlank() || name.isBlank() || category.isBlank()) continue
                add(
                    GroceryDeal(
                        id = id,
                        asin = asin,
                        name = name,
                        unit = item.optString("unit"),
                        category = category,
                        description = item.optString("description"),
                        imageUrl = item.optString("imageUrl").takeIf(::isAmazonImageUrl).orEmpty(),
                        sampleDiscountPercent = item.optInt("sampleDiscountPercent", 0).coerceIn(0, 80),
                    ),
                )
            }
        }
    }

    override fun write(deals: List<GroceryDeal>) {
        val json = JSONArray()
        deals.forEach { deal ->
            json.put(
                JSONObject()
                    .put("id", deal.id)
                    .put("asin", deal.asin)
                    .put("name", deal.name)
                    .put("unit", deal.unit)
                    .put("category", deal.category)
                    .put("description", deal.description)
                    .put("imageUrl", deal.imageUrl)
                    .put("sampleDiscountPercent", deal.sampleDiscountPercent),
            )
        }
        // The v1 copy held typed prices, which the cover must never show again (backlog #53).
        preferences.edit {
            putString(CACHE_KEY, json.toString())
            remove(LEGACY_CACHE_KEY)
        }
    }

    private companion object {
        const val CACHE_KEY = "deal_catalog_v2"
        const val LEGACY_CACHE_KEY = "deal_catalog_v1"
    }
}
