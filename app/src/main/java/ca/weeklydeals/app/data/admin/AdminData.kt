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

    /** How far back an alert keeps a case in the "recent" tier, and a user counts as active (#62). */
    const val RECENT_WINDOW_MS: Long = 7L * 24 * 60 * 60 * 1000

    /**
     * Each user's [CasePriority] (62.1): in danger or with an open alert first, then an alert in the
     * last [RECENT_WINDOW_MS], then quiet. [recentAlerts] may include active ones and older ones.
     */
    fun priorities(
        users: List<UserStatusEntry>,
        activeAlerts: List<AlertEntry>,
        recentAlerts: List<AlertEntry>,
        now: Long,
    ): Map<String, CasePriority> {
        val since = now - RECENT_WINDOW_MS
        val newestActive = activeAlerts.groupBy { it.survivorUid }.mapValues { (_, alerts) -> alerts.maxOf { it.createdAt } }
        val newestRecent = recentAlerts.filter { it.createdAt >= since }
            .groupBy { it.survivorUid }.mapValues { (_, alerts) -> alerts.maxOf { it.createdAt } }
        return users.associate { user ->
            val active = user.status == UserStatus.IN_DANGER || user.activeAlertId != null || user.uid in newestActive
            val tier = when {
                active -> CaseTier.ACTIVE_ALERT
                user.uid in newestRecent -> CaseTier.RECENT_ALERT
                else -> CaseTier.QUIET
            }
            val lastAlertAt = if (active) newestActive[user.uid] ?: newestRecent[user.uid] else newestRecent[user.uid]
            user.uid to CasePriority(tier, lastAlertAt)
        }
    }

    /** Most urgent first: by tier, then newest alert, then most recently seen, then uid. */
    fun sortByPriority(users: List<UserStatusEntry>, priorities: Map<String, CasePriority>): List<UserStatusEntry> =
        users.sortedWith(
            compareBy<UserStatusEntry> { priorities[it.uid]?.tier ?: CaseTier.QUIET }
                .thenByDescending { priorities[it.uid]?.lastAlertAt ?: Long.MIN_VALUE }
                .thenByDescending { it.lastSeenAt ?: Long.MIN_VALUE }
                .thenBy { it.uid },
        )

    /** The dashboard counts (62.2). */
    fun counts(
        users: List<UserStatusEntry>,
        activeAlerts: List<AlertEntry>,
        priorities: Map<String, CasePriority>,
        now: Long,
    ): CaseCounts {
        val since = now - RECENT_WINDOW_MS
        return CaseCounts(
            openAlerts = activeAlerts.size,
            inDanger = users.count { priorities[it.uid]?.tier == CaseTier.ACTIVE_ALERT },
            activeThisWeek = users.count { user ->
                (user.lastSeenAt ?: Long.MIN_VALUE) >= since || priorities[user.uid]?.tier != CaseTier.QUIET
            },
            totalUsers = users.size,
        )
    }

    /** A short label for an account that has no stored name, e.g. "User …a1b2". */
    fun shortUserLabel(uid: String): String = "User …${uid.takeLast(4)}"
}
