package ca.weeklydeals.app.data.admin

/**
 * Thrown (as the flow's failure) by [AdminRepository] flows when a listener fails, for example
 * when Security Rules deny the read. Carries only the operation name, never data, so it is safe
 * to log. The admin ViewModel catches it and shows "Could not load".
 */
class AdminDataException(val operation: String, cause: Throwable? = null) :
    Exception("admin read failed: $operation", cause)

/** Pure helpers shared by the Firestore repository and the admin ViewModel. */
object AdminData {
    /** Users in danger first, then the most recently seen; never-seen users last, then by uid. */
    val STATUS_ORDER: Comparator<UserStatusEntry> =
        compareBy<UserStatusEntry> { if (it.status == UserStatus.IN_DANGER) 0 else 1 }
            .thenByDescending { it.lastSeenAt ?: Long.MIN_VALUE }
            .thenBy { it.uid }

    fun sortUserStatuses(entries: List<UserStatusEntry>): List<UserStatusEntry> = entries.sortedWith(STATUS_ORDER)

    /**
     * Joins the survivor accounts with their status documents. A survivor without a status
     * document is shown as [UserStatus.UNKNOWN]; status documents of non-survivors are ignored.
     */
    fun joinUserStatuses(survivorUids: Collection<String>, statuses: Map<String, UserStatusEntry>): List<UserStatusEntry> =
        sortUserStatuses(
            survivorUids.distinct().map { uid ->
                statuses[uid]?.copy(uid = uid) ?: UserStatusEntry(uid, UserStatus.UNKNOWN, null, null, null)
            },
        )

    /** Newest first. */
    fun sortAlerts(alerts: List<AlertEntry>): List<AlertEntry> = alerts.sortedByDescending { it.createdAt }

    /** A short label for an account that has no stored name, e.g. "User …a1b2". */
    fun shortUserLabel(uid: String): String = "User …${uid.takeLast(4)}"
}
