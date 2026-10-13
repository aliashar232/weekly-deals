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

    /** Survivor status for the admin dashboard; written only by Cloud Functions (backlog 35.2). */
    const val USER_STATUS = "userStatus"

    /** Support staff work contact details, keyed by admin uid (backlog 35.4). */
    const val STAFF_PROFILES = "staffProfiles"

    /** Server-owned settings. `config/adminSecurity.mfaRequired` (default true) gates admin access. */
    const val CONFIG = "config"
    const val ADMIN_SECURITY_DOC = "adminSecurity"

    fun conversation(id: String): String = "$CONVERSATIONS/$id"

    fun messages(id: String): String = "$CONVERSATIONS/$id/$MESSAGES"

    fun sharedDoc(id: String): String = "$SHARED_DOCS/$id"

    /** The owner's push tokens; admins cannot read them. */
    fun devices(uid: String): String = "$USERS/$uid/$DEVICES"

    /** The owner's in-app notifications (#7), written only by Cloud Functions. */
    fun inbox(uid: String): String = "$USERS/$uid/$INBOX"

    /** Keyed by the survivor's uid; deleted when sharing stops (design doc 3.3.3.e). */
    fun liveLocation(uid: String): String = "$LIVE_LOCATIONS/$uid"

    fun userStatus(uid: String): String = "$USER_STATUS/$uid"

    fun staffProfile(uid: String): String = "$STAFF_PROFILES/$uid"

    fun adminSecurity(): String = "$CONFIG/$ADMIN_SECURITY_DOC"
}
