package ca.weeklydeals.app.data.auth

/** Account roles (design doc 3.2.4), stored in the signed-in user's `users/{uid}` document. */
enum class Role(val claim: String) {
    SURVIVOR("survivor"),
    TRUSTED("trusted"),
    ADMIN("admin");

    companion object {
        /** The role for a stored value, or null if it is missing or not recognized. */
        fun fromClaim(value: Any?): Role? = entries.firstOrNull { it.claim == value }
    }
}
