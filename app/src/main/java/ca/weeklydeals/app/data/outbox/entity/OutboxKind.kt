package ca.weeklydeals.app.data.outbox.entity

/**
 * What an [OutboxItem] carries. Stored by name, so the `SOS` literal in
 * `OutboxDao.nextBatch` must stay in step with this constant.
 */
enum class OutboxKind { SOS, MESSAGE, DOC_SHARE, ACK }

/**
 * Delivery state of an [OutboxItem]. Items retry while [PENDING]; the server
 * refusing an item for good moves it to [FAILED] so it stops retrying but is
 * not silently deleted.
 */
enum class OutboxStatus { PENDING, FAILED }
