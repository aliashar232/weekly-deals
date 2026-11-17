package ca.weeklydeals.app.data.remote.dto

/**
 * `resources/{id}` (design doc 3.3.3.d): the default resource directory, written by
 * functions. Fields match the local `ResourceEntity` (3.3.3.c); user-added resources stay
 * on the phone and never appear here.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class ResourceDto(
    var name: String = "",
    /** A local `ResourceCategory` name, e.g. `HOTLINE`. */
    var category: String = "",
    var phone: String = "",
    var website: String = "",
    var address: String = "",
    var open24h: Boolean = false,
    var weeklyHours: String? = null,
)
