package ca.weeklydeals.app

import android.app.Application
import androidx.work.Configuration
import ca.weeklydeals.app.core.AppContainer
import ca.weeklydeals.app.data.outbox.NoopRetrySender
import ca.weeklydeals.app.data.outbox.OutboxWorker

/**
 * Owns the [AppContainer] and configures WorkManager on demand (the default initializer is
 * removed in the manifest) so [OutboxWorker] gets its dependencies through [OutboxWorker.Factory].
 *
 * The sender is a [NoopRetrySender] because the Cloud Functions that deliver alerts, invites and
 * support replies are out of scope (backlog #3/#6): every outbox item retries with backoff
 * rather than being silently dropped or falsely reported as sent.
 */
class WeeklyDealsApplication : Application(), Configuration.Provider {
    val container: AppContainer by lazy { AppContainer(this) }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(OutboxWorker.Factory({ container.outboxDatabase.outboxDao }, NoopRetrySender()))
            .build()
}
