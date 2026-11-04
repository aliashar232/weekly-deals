package ca.weeklydeals.app.data.outbox.entity

/**
 * What an [OutboxItem] carries. Stored by name, so the `SOS` and `SATELLITE_SOS` literals in
 * `OutboxDao.nextBatch` must stay in step with these constants. [SATELLITE_SOS] is the compact
 * copy of an SOS queued for the simulated satellite channel when there is no cell network (47.2).
 */
enum class OutboxKind { SOS, MESSAGE, DOC_SHARE, ACK, SATELLITE_SOS }

/**
 * Delivery state of an [OutboxItem]. Items retry while [PENDING]; the server
 * refusing an item for good moves it to [FAILED] so it stops retrying but is
 * not silently deleted.
 */
enum class OutboxStatus { PENDING, FAILED }
