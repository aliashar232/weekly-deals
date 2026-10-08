package ca.weeklydeals.app.data.auth

/** Account roles (design doc 3.2.4). Each account has exactly one, stored as the custom claim `role`. */
enum class Role(val claim: String) {
    SURVIVOR("survivor"),
    TRUSTED("trusted"),
    ADMIN("admin");

    companion object {
        /** The role for a claim value, or null if it is missing or not a known role. */
        fun fromClaim(value: Any?): Role? = entries.firstOrNull { it.claim == value }
    }
}
