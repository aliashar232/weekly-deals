package ca.weeklydeals.app.ui.wallet

import androidx.lifecycle.ViewModelStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WalletViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun close() { store.clear(); Dispatchers.resetMain() }
    private fun model(gateway: WalletGateway) = WalletViewModel(gateway).also { store.put("wallet", it) }

    @Test fun `amount validation uses exact cents and rejects out of bounds values`() {
        assertEquals(1L, parseSandboxAmount("0.01"))
        assertEquals(1_025L, parseSandboxAmount("10,25"))
        assertEquals(50_000L, parseSandboxAmount("500.00"))
        listOf("0", "-1", "500.01", "1.001", "1e2", "NaN", "", "1,000.00").forEach {
            assertNull("Should reject $it", parseSandboxAmount(it))
        }
    }

    @Test fun `sandbox adds matching balance and history without moving real money`() = runTest {
        val gateway = InMemorySandboxWalletGateway { 100L }
        val model = model(gateway)
        advanceUntilIdle()
        model.setAmount("10.25")
        model.addTestFunds()
        advanceUntilIdle()
        assertEquals(1_025L, model.state.value.snapshot.balanceCents)
        assertEquals(1_025L, model.state.value.snapshot.history.single().amountCents)
        assertEquals(100L, model.state.value.snapshot.history.single().createdAt)
        assertEquals(WalletActionFeedback.ADDED, model.state.value.feedback)
        assertEquals("", model.state.value.amount)
    }

    @Test fun `load failure can retry and failed add preserves balance`() = runTest {
        val gateway = mockk<WalletGateway>()
        coEvery { gateway.load() } throws IllegalStateException()
        val model = model(gateway)
        advanceUntilIdle()
        assertTrue(model.state.value.loadError)
        coEvery { gateway.load() } returns WalletSnapshot(balanceCents = 500)
        model.refresh()
        advanceUntilIdle()
        assertFalse(model.state.value.loadError)
        coEvery { gateway.addSandboxFunds(100) } throws IllegalStateException()
        model.setAmount("1")
        model.addTestFunds()
        advanceUntilIdle()
        assertEquals(500L, model.state.value.snapshot.balanceCents)
        assertEquals(WalletActionFeedback.ERROR, model.state.value.feedback)
        assertFalse(model.state.value.adding)
    }

    @Test fun `repeated taps create only one add while request is running`() = runTest {
        val gateway = mockk<WalletGateway>()
        coEvery { gateway.load() } returns WalletSnapshot()
        val pending = CompletableDeferred<WalletSnapshot>()
        coEvery { gateway.addSandboxFunds(100) } coAnswers { pending.await() }
        val model = model(gateway)
        advanceUntilIdle()
        model.setAmount("1")
        model.addTestFunds()
        runCurrent()
        model.addTestFunds()
        assertTrue(model.state.value.adding)
        coVerify(exactly = 1) { gateway.addSandboxFunds(100) }
        pending.complete(WalletSnapshot(balanceCents = 100))
        advanceUntilIdle()
        assertEquals(100L, model.state.value.snapshot.balanceCents)
    }
}
