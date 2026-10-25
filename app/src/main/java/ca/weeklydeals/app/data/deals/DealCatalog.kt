package ca.weeklydeals.app.data.deals

import kotlinx.coroutines.CancellationException

data class GroceryDeal(
    val id: String,
    val name: String,
    val unit: String,
    val category: String,
    val priceCents: Int,
    val originalPriceCents: Int,
)

enum class DealOrigin(val label: String) {
    LIVE("Live deals"),
    CACHE("Saved deals · offline"),
    DEMO("Sample deals"),
}

data class DealLoadResult(val deals: List<GroceryDeal>, val origin: DealOrigin)

fun interface DealSource {
    suspend fun fetch(): List<GroceryDeal>
}

interface DealCache {
    fun read(): List<GroceryDeal>?
    fun write(deals: List<GroceryDeal>)
}

object DemoDeals {
    val products: List<GroceryDeal> = listOf(
        GroceryDeal("strawberries", "Strawberries", "1 lb container", "Produce", 299, 449),
        GroceryDeal("milk", "Whole Milk", "1 gallon", "Dairy", 349, 499),
        GroceryDeal("bread", "Whole Grain Bread", "24 oz", "Bakery", 219, 349),
    )
}

/** Server data wins; a saved copy or bundled demo set keeps the cover useful offline. */
class DealRepository(
    private val source: DealSource?,
    private val cache: DealCache,
) {
    suspend fun load(): DealLoadResult {
        val liveDeals = try {
            source?.fetch().orEmpty().validated()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }
        if (liveDeals.isNotEmpty()) {
            runCatching { cache.write(liveDeals) }
            return DealLoadResult(liveDeals, DealOrigin.LIVE)
        }

        val cachedDeals = runCatching { cache.read().orEmpty().validated() }.getOrDefault(emptyList())
        return if (cachedDeals.isNotEmpty()) {
            DealLoadResult(cachedDeals, DealOrigin.CACHE)
        } else {
            DealLoadResult(DemoDeals.products, DealOrigin.DEMO)
        }
    }

    private fun List<GroceryDeal>.validated(): List<GroceryDeal> =
        distinctBy(GroceryDeal::id).filter { deal ->
            deal.id.isNotBlank() && deal.name.isNotBlank() && deal.unit.isNotBlank() &&
                deal.category.isNotBlank() && deal.priceCents >= 0 &&
                deal.originalPriceCents >= deal.priceCents
        }
}
