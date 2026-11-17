package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.deals.DealSource
import ca.weeklydeals.app.data.deals.GroceryDeal
import ca.weeklydeals.app.data.remote.dto.DealDto
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/** Reads only the public catalogue from `shoppingCatalog`; there are no client-side writes. */
class FirebaseDealDataSource(private val firestore: FirebaseFirestore) : DealSource {
    override suspend fun fetch(): List<GroceryDeal> =
        firestore.collection(COLLECTION).get(Source.SERVER).await().documents
            .mapNotNull { document ->
                val value = document.toObject(DealDto::class.java) ?: return@mapNotNull null
                value.sortOrder to GroceryDeal(
                    id = document.id,
                    asin = value.asin,
                    name = value.name,
                    unit = value.unit,
                    category = value.category,
                    description = value.description,
                    imageUrl = value.imageUrl.takeIf { ca.weeklydeals.app.data.deals.isAmazonImageUrl(it) }.orEmpty(),
                    sampleDiscountPercent = value.sampleDiscountPercent.coerceIn(0, 80),
                )
            }
            // Sorted here rather than with orderBy, which would drop documents missing sortOrder.
            .sortedBy { (sortOrder, _) -> sortOrder }
            .map { (_, deal) -> deal }

    private companion object {
        const val COLLECTION = "shoppingCatalog"
    }
}
