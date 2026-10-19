package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.UnlockAttemptDao
import ca.weeklydeals.app.data.local.entity.UnlockAttemptEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/**
 * The login history (backlog #17): the time of every unlock and every wrong code, never the
 * typed text (design doc 3.3.3.c). Wrong codes are typed while the database is locked, so the
 * passcode gate queues them and [recordUnlock] writes them together with the unlock itself.
 */
public class UnlockHistoryRepository(
    private val unlockAttemptDao: UnlockAttemptDao,
    private val clock: Clock = System::currentTimeMillis,
) {
    /** The most recent 50 attempts, newest first. */
    public fun observeRecent(): Flow<List<UnlockAttemptEntity>> = unlockAttemptDao.observeRecent()

    /**
     * Records a successful unlock now, after the wrong codes queued at [failedAt]. Blocking:
     * runs on the unlock's background thread, before the dashboard opens.
     */
    public fun recordUnlock(failedAt: List<Long>) {
        val failures = failedAt.map { UnlockAttemptEntity(id = UUID.randomUUID().toString(), at = it, success = false) }
        val unlock = UnlockAttemptEntity(id = UUID.randomUUID().toString(), at = clock(), success = true)
        unlockAttemptDao.recordAll(failures + unlock)
    }
}
