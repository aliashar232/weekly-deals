package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.ui.wallet.WalletTransaction
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FirestoreWalletGatewayTest {
    private val firestore = mockk<FirebaseFirestore>()
    private val auth = mockk<FirebaseAuth>()
    private val user = mockk<FirebaseUser>()
    private val walletSnapshot = mockk<DocumentSnapshot>()
    private val historySnapshot = mockk<QuerySnapshot>()
    private val walletRef = mockk<DocumentReference>()

    private class RecordingInvoker(var failure: Exception? = null, var balance: Long = 0) : CallableInvoker {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()

        override suspend fun call(name: String, data: Map<String, Any?>?): Any? {
            calls += name to data
            failure?.let { throw it }
            return mapOf("txId" to "tx", "balanceCents" to balance, "credited" to true)
        }
    }

    private fun signedIn() {
        every { auth.currentUser } returns user
        every { user.uid } returns "survivor-me"
        val wallets = mockk<CollectionReference>()
        val transactions = mockk<CollectionReference>()
        val ordered = mockk<Query>()
        val limited = mockk<Query>()
        every { firestore.collection("wallets") } returns wallets
        every { wallets.document("survivor-me") } returns walletRef
        every { walletRef.get(Source.SERVER) } returns Tasks.forResult(walletSnapshot)
        every { walletRef.collection("transactions") } returns transactions
        every { transactions.orderBy("createdAt", Query.Direction.DESCENDING) } returns ordered
        every { ordered.limit(50L) } returns limited
        every { limited.get(Source.SERVER) } returns Tasks.forResult(historySnapshot)
    }

    private fun stored(balance: Long?, vararg history: Triple<String, Long?, Long?>) {
        every { walletSnapshot.getLong("balanceCents") } returns balance
        every { historySnapshot.documents } returns history.map { (id, amount, seconds) ->
            mockk<DocumentSnapshot>().also {
                every { it.id } returns id
                every { it.getLong("amountCents") } returns amount
                every { it.getTimestamp("createdAt") } returns seconds?.let { s -> Timestamp(s, 0) }
            }
        }
    }

    private fun gateway(invoker: CallableInvoker = RecordingInvoker(), ids: Iterator<String> = listOf("client-tx-1", "client-tx-2").iterator()) =
        FirestoreWalletGateway(firestore, auth, invoker) { ids.next() }

    @Test fun `loads the owner's balance and newest transactions from the server`() = runTest {
        signedIn()
        stored(1_750, Triple("new", 500L, 2L), Triple("old", 1_250L, 1L))

        val snapshot = gateway().load()

        assertEquals(1_750L, snapshot.balanceCents)
        assertEquals(listOf(WalletTransaction("new", 500, 2_000), WalletTransaction("old", 1_250, 1_000)), snapshot.history)
        verify(exactly = 1) { firestore.collection("wallets") }
        verify(exactly = 1) { walletRef.get(Source.SERVER) }
    }

    @Test fun `a wallet that does not exist yet is empty`() = runTest {
        signedIn()
        stored(null)

        val snapshot = gateway().load()

        assertEquals(0L, snapshot.balanceCents)
        assertTrue(snapshot.history.isEmpty())
    }

    @Test fun `skips malformed transactions`() = runTest {
        signedIn()
        stored(100, Triple("ok", 100L, 1L), Triple("no-amount", null, 1L), Triple("negative", -5L, 1L), Triple("no-time", 10L, null))

        assertEquals(listOf("ok"), gateway().load().history.map { it.id })
    }

    @Test fun `refuses to load when signed out and reads nothing`() = runTest {
        every { auth.currentUser } returns null

        try {
            gateway().load()
            fail("Expected the load to fail")
        } catch (_: IllegalStateException) {
        }
        verify { firestore wasNot Called }
    }

    @Test fun `top-up calls the function with the amount and a client id, then re-reads the ledger`() = runTest {
        signedIn()
        stored(1_250, Triple("tx", 1_250L, 1L))
        val invoker = RecordingInvoker(balance = 1_250)

        val snapshot = gateway(invoker).addSandboxFunds(1_250)

        assertEquals(listOf(CloudFunctions.ADD_SANDBOX_FUNDS to mapOf<String, Any?>("amountCents" to 1_250, "clientTxId" to "client-tx-1")), invoker.calls)
        assertEquals(1_250L, snapshot.balanceCents)
        assertEquals(1, snapshot.history.size)
    }

    @Test fun `retrying the same amount after a failure reuses the client id so it is credited once`() = runTest {
        signedIn()
        stored(500)
        val invoker = RecordingInvoker(failure = IllegalStateException("offline"))
        val wallet = gateway(invoker)

        runCatching { wallet.addSandboxFunds(500) }
        invoker.failure = null
        wallet.addSandboxFunds(500)

        assertEquals(listOf("client-tx-1", "client-tx-1"), invoker.calls.map { it.second?.get("clientTxId") })
    }

    @Test fun `a timed-out or cancelled top-up is also retried with the same id`() = runTest {
        signedIn()
        stored(500)
        val invoker = RecordingInvoker(failure = CancellationException("timeout"))
        val wallet = gateway(invoker)

        runCatching { wallet.addSandboxFunds(500) }
        invoker.failure = null
        wallet.addSandboxFunds(500)

        assertEquals(listOf("client-tx-1", "client-tx-1"), invoker.calls.map { it.second?.get("clientTxId") })
    }

    @Test fun `a new top-up after a success, or a different amount, gets a new client id`() = runTest {
        signedIn()
        stored(500)
        val invoker = RecordingInvoker(failure = IllegalStateException("offline"))
        val ids = listOf("client-tx-1", "client-tx-2", "client-tx-3").iterator()
        val wallet = gateway(invoker, ids)

        runCatching { wallet.addSandboxFunds(500) }
        invoker.failure = null
        wallet.addSandboxFunds(700)
        wallet.addSandboxFunds(700)

        assertEquals(listOf("client-tx-1", "client-tx-2", "client-tx-3"), invoker.calls.map { it.second?.get("clientTxId") })
    }

    @Test fun `shows the server balance when re-reading fails after a credit`() = runTest {
        signedIn()
        stored(100, Triple("tx", 100L, 1L))
        val invoker = RecordingInvoker(balance = 600)
        val wallet = gateway(invoker)
        wallet.load()
        every { walletRef.get(Source.SERVER) } returns Tasks.forException(IllegalStateException("offline"))

        val snapshot = wallet.addSandboxFunds(500)

        assertEquals(600L, snapshot.balanceCents)
        assertEquals(listOf("tx"), snapshot.history.map { it.id })
    }

    @Test fun `rejects amounts outside the sandbox limit without calling the server`() = runTest {
        val invoker = RecordingInvoker()
        for (amount in listOf(0L, -1L, 50_001L)) {
            try {
                gateway(invoker).addSandboxFunds(amount)
                fail("Expected $amount to be rejected")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertTrue(invoker.calls.isEmpty())
    }
}
