package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.ui.wallet.MAX_SANDBOX_ADD_CENTS
import ca.weeklydeals.app.ui.wallet.WalletGateway
import ca.weeklydeals.app.ui.wallet.WalletSnapshot
import ca.weeklydeals.app.ui.wallet.WalletTransaction
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * The sandbox wallet backed by the Firestore ledger (backlog 46.2). Reads go straight to
 * `wallets/{uid}` and its `transactions`, which the rules let only the owning survivor read; top-ups
 * go through [CloudFunctions.ADD_SANDBOX_FUNDS], because no client may write a balance.
 *
 * Test funds only: nothing here charges a card or moves real money. Reads use the server, never a
 * cache, and the gateway is created only for the unlocked hidden app. Amounts are never logged.
 */
class FirestoreWalletGateway(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val invoker: CallableInvoker,
    private val newClientTxId: () -> String = { UUID.randomUUID().toString() },
) : WalletGateway {

    // A top-up whose outcome is unknown (failed, timed out or cancelled). Asking for the same amount
    // again reuses its id, so the server credits it at most once even if the first call got through.
    private var pending: Pair<Long, String>? = null
    private var lastHistory: List<WalletTransaction> = emptyList()

    override suspend fun load(): WalletSnapshot {
        val uid = auth.currentUser?.uid ?: error("Sign in to view the wallet.")
        val wallet = firestore.collection(WALLETS).document(uid)
        val balance = wallet.get(Source.SERVER).await().getLong(BALANCE_CENTS) ?: 0L
        val history = wallet.collection(TRANSACTIONS)
            .orderBy(CREATED_AT, Query.Direction.DESCENDING)
            .limit(HISTORY_LIMIT)
            .get(Source.SERVER).await().documents.mapNotNull { document ->
                val amount = document.getLong(AMOUNT_CENTS)?.takeIf { it > 0 } ?: return@mapNotNull null
                val createdAt = document.getTimestamp(CREATED_AT) ?: return@mapNotNull null
                WalletTransaction(document.id, amount, createdAt.toDate().time)
            }
        lastHistory = history
        return WalletSnapshot(balanceCents = balance, history = history)
    }

    override suspend fun addSandboxFunds(amountCents: Long): WalletSnapshot {
        require(amountCents in 1..MAX_SANDBOX_ADD_CENTS)
        val clientTxId = pending?.takeIf { it.first == amountCents }?.second ?: newClientTxId()
        pending = amountCents to clientTxId
        val response = invoker.call(
            CloudFunctions.ADD_SANDBOX_FUNDS,
            mapOf("amountCents" to amountCents.toInt(), "clientTxId" to clientTxId),
        ) as? Map<*, *>
        pending = null
        val balance = (response?.get(BALANCE_CENTS) as? Number)?.toLong()
        // The credit is already stored; if re-reading fails, show the balance the server returned.
        return try {
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WalletSnapshot(balanceCents = balance ?: throw e, history = lastHistory)
        }
    }

    private companion object {
        const val WALLETS = "wallets"
        const val TRANSACTIONS = "transactions"
        const val BALANCE_CENTS = "balanceCents"
        const val AMOUNT_CENTS = "amountCents"
        const val CREATED_AT = "createdAt"
        const val HISTORY_LIMIT = 50L
    }
}
