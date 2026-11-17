package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `shoppingCatalog/{asin}` (design doc 3.3.3.d, backlog #53): the public, hand-picked Amazon.ca catalogue,
 * written by admins or the catalogue seed script. Fields mirror the cover screen's `GroceryDeal`.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class DealDto(
    var asin: String = "",
    var name: String = "",
    var unit: String = "",
    var category: String = "",
    var description: String = "",
    var imageUrl: String = "",
    var sampleDiscountPercent: Int = 0,
    var sortOrder: Long = 0,
    var updatedAt: Timestamp = Timestamp(0, 0),
)
