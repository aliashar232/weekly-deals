package ca.weeklydeals.app.data.notifications

import kotlinx.coroutines.flow.Flow

/**
 * One in-app notification (#7). Holds only what kind of event happened and in which
 * conversation; the real text is built from local data after unlock.
 */
data class InboxEntry(
    val id: String,
    val type: String,
    val conversationId: String?,
    val createdAt: Long,
    val read: Boolean,
)

/** The signed-in account's in-app notifications, newest first. Only read after unlock. */
interface InboxSource {
    /** Emits the latest entries; fails if no account is signed in or the listener errors. */
    fun observe(): Flow<List<InboxEntry>>

    suspend fun markRead(id: String)
}
