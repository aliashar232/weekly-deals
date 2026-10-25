package ca.weeklydeals.app.data.deals

import android.content.SharedPreferences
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
                val name = item.optString("name")
                val unit = item.optString("unit")
                val category = item.optString("category")
                if (id.isBlank() || name.isBlank() || unit.isBlank() || category.isBlank()) continue
                add(
                    GroceryDeal(
                        id = id,
                        name = name,
                        unit = unit,
                        category = category,
                        priceCents = item.optInt("priceCents", -1),
                        originalPriceCents = item.optInt("originalPriceCents", -1),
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
                    .put("name", deal.name)
                    .put("unit", deal.unit)
                    .put("category", deal.category)
                    .put("priceCents", deal.priceCents)
                    .put("originalPriceCents", deal.originalPriceCents),
            )
        }
        preferences.edit().putString(CACHE_KEY, json.toString()).apply()
    }

    private companion object {
        const val CACHE_KEY = "deal_catalog_v1"
    }
}
