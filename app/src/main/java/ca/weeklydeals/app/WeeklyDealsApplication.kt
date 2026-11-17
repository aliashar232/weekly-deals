package ca.weeklydeals.app

import android.app.Application
import androidx.work.Configuration
import ca.weeklydeals.app.core.AppContainer
import ca.weeklydeals.app.data.fakecall.AndroidFakeCallAlarms
import ca.weeklydeals.app.data.fakecall.FakeCallScheduler
import ca.weeklydeals.app.data.fakecall.SharedPreferencesFakeCallTimeStore
import ca.weeklydeals.app.data.outbox.OutboxScheduler
import ca.weeklydeals.app.data.outbox.OutboxWorker

/**
 * Owns the [AppContainer] and configures WorkManager on demand (the default initializer is
 * removed in the manifest) so [OutboxWorker] gets its dependencies through [OutboxWorker.Factory].
 *
 * The sender is `AppContainer.outboxSender` (backlog 22.3). On a project without the alert
 * function deployed, queued SOS alerts keep retrying with backoff rather than being silently
 * dropped or falsely reported as sent; messages are written to Firestore and work there.
 */
class WeeklyDealsApplication : Application(), Configuration.Provider {
    val container: AppContainer by lazy { AppContainer(this) }

    /** The fake-call scheduler (63.1). Kept apart from the container: it needs no unlocked database. */
    val fakeCallScheduler: FakeCallScheduler by lazy { FakeCallScheduler(AndroidFakeCallAlarms(this), SharedPreferencesFakeCallTimeStore(this)) }
    override fun onCreate() {
        super.onCreate()
        if (java.io.File(noBackupFilesDir, ca.weeklydeals.app.data.checkin.EncryptedCheckInStore.FILE_NAME).isFile) {
            ca.weeklydeals.app.data.checkin.CheckInWork.recover(this)
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(
                OutboxWorker.Factory(
                    dbProvider = { container.outboxDatabase.outboxDao },
                    sender = container.outboxSender,
                    rescheduleAfter = OutboxScheduler(this)::enqueueRetry,
                ),
            )
            .build()
}
