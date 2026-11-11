package ca.weeklydeals.app.data.deals

import kotlinx.coroutines.CancellationException

/**
 * One hand-picked Amazon.ca product in the cover catalogue (backlog #53). It carries no price:
 * a typed price goes stale, so the card says "See today's price" and Amazon shows the live one.
 */
data class GroceryDeal(
    val id: String,
    val asin: String,
    val name: String,
    val unit: String,
    val category: String,
    val description: String,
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

/** Amazon product IDs are 10 upper-case letters or digits. */
private val ASIN = Regex("^[A-Z0-9]{10}$")

fun isValidAsin(asin: String): Boolean = ASIN.matches(asin)

/** Bundled copy of the starter catalogue, so the cover stays real with no backend and no cache. */
object DemoDeals {
    val products: List<GroceryDeal> = listOf(
        GroceryDeal(
            id = "B0BS1QCFHX",
            asin = "B0BS1QCFHX",
            name = "Sony WH-CH720N Headphones",
            unit = "Wireless, noise cancelling",
            category = "Electronics",
            description = "Lightweight over-ear headphones with noise cancelling and a built-in microphone.",
        ),
        GroceryDeal(
            id = "B0CSDVLYVS",
            asin = "B0CSDVLYVS",
            name = "Pampers Swaddlers Diapers",
            unit = "Choose size and count",
            category = "Baby",
            description = "Soft diapers for newborns and babies. Pick the size and pack count on Amazon.",
        ),
        GroceryDeal(
            id = "B08D6J85L8",
            asin = "B08D6J85L8",
            name = "Tcamp Multicolour Christmas Lights",
            unit = "Waterproof, connectable",
            category = "Holiday",
            description = "Colourful string lights for the tree, windows or porch. Link several strings together.",
        ),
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
            deal.id.isNotBlank() && isValidAsin(deal.asin) && deal.name.isNotBlank() &&
                deal.category.isNotBlank()
        }
}
