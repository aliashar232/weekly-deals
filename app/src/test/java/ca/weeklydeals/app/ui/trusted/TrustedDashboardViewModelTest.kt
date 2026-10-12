package ca.weeklydeals.app.ui.trusted

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.trusted.SupportedPerson
import ca.weeklydeals.app.data.trusted.TrustedDashboardGateway
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class TrustedDashboardViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private lateinit var gateway: TrustedDashboardGateway
    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        gateway = mockk()
    }
    @After fun close() { store.clear(); Dispatchers.resetMain() }
    private fun model() = TrustedDashboardViewModel(gateway) { NOW }.also { store.put("trusted", it) }
    private fun person(
        pairingId: String = "pairing-1",
        lastSeenAt: Long? = null,
        sharedFields: Map<String, String> = emptyMap(),
    ) = SupportedPerson(pairingId, "conversation-$pairingId", "survivorUid7f3a", lastSeenAt, sharedFields)

    @Test fun lastSeenNullShowsNotSharedText() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person(lastSeenAt = null))
        val model = model()
        advanceUntilIdle()
        val shown = model.state.value.people.single()
        assertEquals("Hasn't shared when they were last active", shown.lastSeen)
        assertEquals("Connected", shown.status)
        assertEquals("Person · 7f3a", shown.label)
        assertFalse(model.state.value.loading)
    }

    @Test fun lastSeenUsesInjectedClockForRelativeText() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(
            person("a", lastSeenAt = NOW - 5 * MINUTE),
            person("b", lastSeenAt = NOW - 2 * HOUR),
            person("c", lastSeenAt = NOW - 1 * DAY),
            person("d", lastSeenAt = NOW - 10_000),
        )
        val model = model()
        advanceUntilIdle()
        assertEquals(
            listOf("Last active 5 minutes ago", "Last active 2 hours ago", "Last active 1 day ago", "Last active just now"),
            model.state.value.people.map { it.lastSeen },
        )
    }

    @Test fun sharedFieldsGetReadableLabelsInFixedOrder() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(
            person("a", sharedFields = mapOf("medicalInfo" to "Allergy", "situationSummary" to "Moving soon", "documentsToGather" to " ")),
            person("b"),
        )
        val model = model()
        advanceUntilIdle()
        val (first, second) = model.state.value.people
        assertEquals(listOf("Situation summary", "Medical information"), first.sharedFields.map { it.label })
        assertEquals(listOf("Moving soon", "Allergy"), first.sharedFields.map { it.value })
        assertTrue(second.sharedFields.isEmpty())
    }

    @Test fun refreshReloadsFromGateway() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"))
        val model = model()
        advanceUntilIdle()
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"), person("b", lastSeenAt = NOW - 3 * MINUTE))
        model.refresh()
        advanceUntilIdle()
        coVerify(exactly = 2) { gateway.loadSupportedPeople() }
        assertEquals(listOf("a", "b"), model.state.value.people.map { it.pairingId })
        assertEquals("Last active 3 minutes ago", model.state.value.people[1].lastSeen)
    }

    @Test fun gatewayFailureShowsErrorWithoutStalePeople() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a", sharedFields = mapOf("medicalInfo" to "Private")))
        val model = model()
        advanceUntilIdle()
        model.selectPerson("a")
        assertEquals("a", model.state.value.selectedPerson?.pairingId)
        coEvery { gateway.loadSupportedPeople() } throws IllegalStateException("Offline")
        model.refresh()
        advanceUntilIdle()
        assertNotNull(model.state.value.error)
        assertTrue(model.state.value.people.isEmpty())
        assertNull(model.state.value.selectedPairingId)
        assertFalse(model.state.value.loading)
    }

    @Test fun initialFailureShowsError() = runTest {
        coEvery { gateway.loadSupportedPeople() } throws IllegalStateException("Offline")
        val model = model()
        advanceUntilIdle()
        assertNotNull(model.state.value.error)
        assertFalse(model.state.value.loading)
    }

    @Test fun selectionKeepsKnownPersonAndClears() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"))
        val model = model()
        advanceUntilIdle()
        model.selectPerson("unknown")
        assertNull(model.state.value.selectedPairingId)
        model.selectPerson("a")
        model.refresh()
        advanceUntilIdle()
        assertEquals("conversation-a", model.state.value.selectedPerson?.conversationId)
        model.clearSelection()
        assertNull(model.state.value.selectedPerson)
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
