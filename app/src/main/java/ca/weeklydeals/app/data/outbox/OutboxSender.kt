package ca.weeklydeals.app.data.outbox

import ca.weeklydeals.app.data.outbox.entity.OutboxItem

/** Outcome of one delivery attempt. */
sealed interface SendResult {
    /** The server accepted the item; it can be deleted locally. */
    data object Ok : SendResult

    /** Transient failure (offline, timeout, 5xx); try again later with backoff. */
    data object Retry : SendResult

    /** The server refused the item for good; keep it, marked FAILED. */
    data object Rejected : SendResult
}

/** Delivers one [OutboxItem] to the backend. */
fun interface OutboxSender {
    suspend fun send(item: OutboxItem): SendResult
}

/**
 * The sender bound until the backend exists. The real sender calls Cloud
 * Functions for alerts, invites and support replies, which are out of scope
 * for this story set (backlog #3 and #6). Until then every item answers
 * [SendResult.Retry], so it stays queued with backoff and nothing is silently
 * dropped or falsely reported as sent.
 */
class NoopRetrySender : OutboxSender {
    override suspend fun send(item: OutboxItem): SendResult = SendResult.Retry
}
