package ca.weeklydeals.app.data.remote

/**
 * Cloud Firestore collection names and document paths (design doc 3.3.3.d). The names
 * must match `firebase/firestore.rules` exactly; anything not listed there is denied.
 */
object FirestorePaths {
    const val USERS = "users"
    const val PAIRINGS = "pairings"
    const val INVITES = "invites"
    const val CONVERSATIONS = "conversations"
    const val MESSAGES = "messages"
    const val ALERTS = "alerts"
    const val LIVE_LOCATIONS = "liveLocations"
    const val SHARED_DOCS = "sharedDocs"
    const val SUPPORT_CASES = "supportCases"
    const val CASE_LINKS = "caseLinks"
    const val DEALS = "deals"
    const val RESOURCES = "resources"
    const val AUDIT_LOG = "auditLog"
    const val DEVICES = "devices"
    const val INBOX = "inbox"

    fun conversation(id: String): String = "$CONVERSATIONS/$id"

    fun messages(id: String): String = "$CONVERSATIONS/$id/$MESSAGES"

    fun sharedDoc(id: String): String = "$SHARED_DOCS/$id"

    /** The owner's push tokens; admins cannot read them. */
    fun devices(uid: String): String = "$USERS/$uid/$DEVICES"

    /** The owner's in-app notifications (#7), written only by Cloud Functions. */
    fun inbox(uid: String): String = "$USERS/$uid/$INBOX"

    /** Keyed by the survivor's uid; deleted when sharing stops (design doc 3.3.3.e). */
    fun liveLocation(uid: String): String = "$LIVE_LOCATIONS/$uid"
}
