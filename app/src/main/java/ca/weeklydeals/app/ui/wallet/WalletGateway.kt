package ca.weeklydeals.app.ui.wallet

import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class WalletTransaction(val id: String, val amountCents: Long, val createdAt: Long)
data class WalletSnapshot(val balanceCents: Long = 0, val history: List<WalletTransaction> = emptyList())

/** UI contract for story 46.3. All amounts in this contract are sandbox CAD cents. */
interface WalletGateway {
    suspend fun load(): WalletSnapshot
    suspend fun addSandboxFunds(amountCents: Long): WalletSnapshot
}

/** A process-local preview store. It makes no requests and cannot charge a card or move money. */
class InMemorySandboxWalletGateway(private val clock: () -> Long = System::currentTimeMillis) : WalletGateway {
    private val mutex = Mutex()
    private var snapshot = WalletSnapshot()

    override suspend fun load(): WalletSnapshot = mutex.withLock { snapshot }

    override suspend fun addSandboxFunds(amountCents: Long): WalletSnapshot = mutex.withLock {
        require(amountCents in 1..MAX_SANDBOX_ADD_CENTS)
        snapshot = WalletSnapshot(
            balanceCents = Math.addExact(snapshot.balanceCents, amountCents),
            history = (listOf(WalletTransaction(UUID.randomUUID().toString(), amountCents, clock())) + snapshot.history).take(50),
        )
        snapshot
    }
}

const val MAX_SANDBOX_ADD_CENTS = 50_000L
