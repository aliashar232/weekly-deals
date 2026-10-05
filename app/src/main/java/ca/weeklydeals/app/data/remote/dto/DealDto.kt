package ca.weeklydeals.app.data.remote.dto

import com.google.firebase.Timestamp

/**
 * `deals/{id}` (design doc 3.3.3.d, 3.3.6): public cover-app deals written by the
 * `scrapeDeals` function. Fields mirror the cover screen's `GroceryProduct`.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class DealDto(
    var name: String = "",
    var unit: String = "",
    var category: String = "",
    var priceCents: Int = 0,
    var originalPriceCents: Int = 0,
    var updatedAt: Timestamp = Timestamp(0, 0),
)
