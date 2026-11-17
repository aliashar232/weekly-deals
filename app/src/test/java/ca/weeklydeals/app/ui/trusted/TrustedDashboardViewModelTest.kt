package ca.weeklydeals.app.ui.trusted

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.trusted.SupportedPerson
import ca.weeklydeals.app.data.trusted.TrustedDashboardGateway
import ca.weeklydeals.app.data.trusted.TrustedAlert
import ca.weeklydeals.app.data.trusted.TrustedAlertStatus
import ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult
import ca.weeklydeals.app.data.trusted.TrustedLiveLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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
        coEvery { gateway.loadAlerts() } returns emptyList()
        every { gateway.observeLiveLocation(any()) } returns flowOf(null)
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
        assertNull(shown.lastSeenMinutes)
        assertEquals("survivorUid7f3a", shown.survivorUid)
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
            listOf(5L, 120L, 1440L, 0L),
            model.state.value.people.map { it.lastSeenMinutes },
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
        assertEquals(listOf(R.string.trusted_field_situation, R.string.trusted_field_medical), first.sharedFields.map { it.labelRes })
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
        assertEquals(3L, model.state.value.people[1].lastSeenMinutes)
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

    @Test fun unavailableAcknowledgementDoesNotPretendToSave() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person())
        coEvery { gateway.loadAlerts() } returns listOf(alert())
        coEvery { gateway.acknowledgeAlert("alert-1") } returns AlertAcknowledgementResult.Unavailable
        val model = model()
        advanceUntilIdle()
        model.acknowledgeAlert("alert-1")
        advanceUntilIdle()
        assertEquals(AlertActionState.UNAVAILABLE, model.state.value.alertActions["alert-1"])
        assertFalse(model.state.value.alerts.single().acknowledgedByMe)
    }

    @Test fun acknowledgementSuccessRequiresServerAndDoubleTapIsIgnored() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person())
        coEvery { gateway.loadAlerts() } returns listOf(alert())
        val pending = CompletableDeferred<AlertAcknowledgementResult>()
        coEvery { gateway.acknowledgeAlert("alert-1") } coAnswers { pending.await() }
        val model = model()
        advanceUntilIdle()
        model.acknowledgeAlert("alert-1")
        runCurrent()
        model.acknowledgeAlert("alert-1")
        assertEquals(AlertActionState.SENDING, model.state.value.alertActions["alert-1"])
        coVerify(exactly = 1) { gateway.acknowledgeAlert("alert-1") }
        pending.complete(AlertAcknowledgementResult.Acknowledged)
        advanceUntilIdle()
        assertTrue(model.state.value.alerts.single().acknowledgedByMe)
        assertEquals(AlertActionState.ACKNOWLEDGED, model.state.value.alertActions["alert-1"])
    }

    @Test fun failedAcknowledgementCanRetryAndDoesNotChangeAlert() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person())
        coEvery { gateway.loadAlerts() } returns listOf(alert())
        coEvery { gateway.acknowledgeAlert("alert-1") } throws IllegalStateException()
        val model = model()
        advanceUntilIdle()
        model.acknowledgeAlert("alert-1")
        advanceUntilIdle()
        assertEquals(AlertActionState.ERROR, model.state.value.alertActions["alert-1"])
        assertFalse(model.state.value.alerts.single().acknowledgedByMe)
        coEvery { gateway.acknowledgeAlert("alert-1") } returns AlertAcknowledgementResult.Acknowledged
        model.acknowledgeAlert("alert-1")
        advanceUntilIdle()
        assertTrue(model.state.value.alerts.single().acknowledgedByMe)
    }

    @Test fun liveLocationIsCheckingUntilTheServerAnswersThenShown() = runTest {
        val live = MutableStateFlow<TrustedLiveLocation?>(null)
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"))
        every { gateway.observeLiveLocation("survivorUid7f3a") } returns flow { live.collect { emit(it) } }
        val model = model()
        advanceUntilIdle()
        assertEquals(LiveLocationState.Checking, model.state.value.liveLocation)
        model.selectPerson("a")
        advanceUntilIdle()
        assertEquals(LiveLocationState.NotShared, model.state.value.liveLocation)
        live.value = LOCATION
        advanceUntilIdle()
        assertEquals(LiveLocationState.Shared(LOCATION), model.state.value.liveLocation)
    }

    @Test fun revokedShareDisappearsAtOnce() = runTest {
        val live = MutableStateFlow<TrustedLiveLocation?>(LOCATION)
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"))
        every { gateway.observeLiveLocation(any()) } returns live
        val model = model()
        advanceUntilIdle()
        model.selectPerson("a")
        advanceUntilIdle()
        assertEquals(LiveLocationState.Shared(LOCATION), model.state.value.liveLocation)
        live.value = null
        advanceUntilIdle()
        assertEquals(LiveLocationState.NotShared, model.state.value.liveLocation)
    }

    @Test fun switchingPersonStopsTheOldLocationAndClearsIt() = runTest {
        val first = MutableStateFlow<TrustedLiveLocation?>(LOCATION)
        val second = MutableStateFlow<TrustedLiveLocation?>(null)
        coEvery { gateway.loadSupportedPeople() } returns listOf(
            SupportedPerson("a", "conversation-a", "survivor-a", null, emptyMap()),
            SupportedPerson("b", "conversation-b", "survivor-b", null, emptyMap()),
        )
        every { gateway.observeLiveLocation("survivor-a") } returns first
        every { gateway.observeLiveLocation("survivor-b") } returns second
        val model = model()
        advanceUntilIdle()
        model.selectPerson("a")
        advanceUntilIdle()
        assertEquals(LiveLocationState.Shared(LOCATION), model.state.value.liveLocation)
        model.selectPerson("b")
        advanceUntilIdle()
        assertEquals(LiveLocationState.NotShared, model.state.value.liveLocation)
        first.value = LOCATION.copy(latitude = 1.0)
        advanceUntilIdle()
        assertEquals(LiveLocationState.NotShared, model.state.value.liveLocation)
        assertEquals(0, first.subscriptionCount.value)
    }

    @Test fun leavingThePersonOrAFailedRefreshClearsTheLocation() = runTest {
        val live = MutableStateFlow<TrustedLiveLocation?>(LOCATION)
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"))
        every { gateway.observeLiveLocation(any()) } returns live
        val model = model()
        advanceUntilIdle()
        model.selectPerson("a")
        advanceUntilIdle()
        model.clearSelection()
        assertEquals(LiveLocationState.Checking, model.state.value.liveLocation)
        advanceUntilIdle()
        assertEquals(0, live.subscriptionCount.value)

        model.selectPerson("a")
        advanceUntilIdle()
        coEvery { gateway.loadSupportedPeople() } throws IllegalStateException("Offline")
        model.refresh()
        advanceUntilIdle()
        assertEquals(LiveLocationState.Checking, model.state.value.liveLocation)
        assertEquals(0, live.subscriptionCount.value)
    }

    @Test fun aFailingLocationStreamReadsAsNotShared() = runTest {
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"))
        every { gateway.observeLiveLocation(any()) } returns flow { throw IllegalStateException("denied") }
        val model = model()
        advanceUntilIdle()
        model.selectPerson("a")
        advanceUntilIdle()
        assertEquals(LiveLocationState.NotShared, model.state.value.liveLocation)
    }

    @Test fun selectingTheSamePersonTwiceKeepsOneListener() = runTest {
        val live = MutableStateFlow<TrustedLiveLocation?>(LOCATION)
        coEvery { gateway.loadSupportedPeople() } returns listOf(person("a"))
        every { gateway.observeLiveLocation(any()) } returns live
        val model = model()
        advanceUntilIdle()
        model.selectPerson("a")
        model.selectPerson("a")
        advanceUntilIdle()
        assertEquals(1, live.subscriptionCount.value)
        verify(exactly = 1) { gateway.observeLiveLocation("survivorUid7f3a") }
    }

    private fun alert() = TrustedAlert("alert-1", "survivorUid7f3a", NOW,
        TrustedAlertStatus.ACTIVE, acknowledgedByMe = false)

    private companion object {
        const val NOW = 1_800_000_000_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
        val LOCATION = TrustedLiveLocation(53.5461, -113.4938, 12.0, NOW - MINUTE)
    }
}
