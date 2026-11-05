package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.remote.dto.AlertDto
import ca.weeklydeals.app.data.trusted.AlertAcknowledgementResult
import ca.weeklydeals.app.data.trusted.TrustedAlertLocation
import ca.weeklydeals.app.data.trusted.TrustedAlertStatus
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import io.mockk.every
import io.mockk.Called
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class FirebaseTrustedAlertSourceTest {
    private val firestore = mockk<FirebaseFirestore>()
    private val auth = mockk<FirebaseAuth>()
    private val user = mockk<FirebaseUser>()

    private fun signedIn() {
        every { auth.currentUser } returns user
        every { user.uid } returns "trusted-me"
    }

    @Test fun `loads only alerts addressed to this account and ignores unknown status`() = runTest {
        signedIn()
        val collection = mockk<CollectionReference>()
        val query = mockk<Query>()
        val snapshot = mockk<QuerySnapshot>()
        every { firestore.collection("alerts") } returns collection
        every { collection.whereArrayContains("recipientUids", "trusted-me") } returns query
        every { query.get(Source.SERVER) } returns Tasks.forResult(snapshot)
        fun document(id: String, status: String, seconds: Long, acknowledged: Boolean) =
            mockk<DocumentSnapshot>().also {
                every { it.id } returns id
                every { it.toObject(AlertDto::class.java) } returns AlertDto(
                    survivorUid = "survivor-1", status = status, createdAt = Timestamp(seconds, 0),
                    acknowledgements = if (acknowledged) mapOf("trusted-me" to Timestamp(seconds, 0)) else emptyMap(),
                )
            }
        every { snapshot.documents } returns listOf(
            document("old", AlertDto.STATUS_ACTIVE, 1, false),
            document("new", AlertDto.STATUS_ACKNOWLEDGED, 2, true),
            document("unknown", "future-type", 3, false),
        )
        val alerts = FirebaseTrustedAlertSource(firestore, auth).loadAlerts()
        assertEquals(listOf("new", "old"), alerts.map { it.id })
        assertEquals(TrustedAlertStatus.ACKNOWLEDGED, alerts.first().status)
        assertTrue(alerts.first().acknowledgedByMe)
        assertFalse(alerts.last().acknowledgedByMe)
        verify(exactly = 1) { collection.whereArrayContains("recipientUids", "trusted-me") }
    }

    @Test fun `alerts carry their location, marked when it is the last shared one`() = runTest {
        signedIn()
        val collection = mockk<CollectionReference>()
        val query = mockk<Query>()
        val snapshot = mockk<QuerySnapshot>()
        every { firestore.collection("alerts") } returns collection
        every { collection.whereArrayContains("recipientUids", "trusted-me") } returns query
        every { query.get(Source.SERVER) } returns Tasks.forResult(snapshot)
        fun document(id: String, dto: AlertDto) = mockk<DocumentSnapshot>().also {
            every { it.id } returns id
            every { it.toObject(AlertDto::class.java) } returns dto
        }
        every { snapshot.documents } returns listOf(
            document("fresh", AlertDto(survivorUid = "s", createdAt = Timestamp(3, 0),
                latitude = 53.5, longitude = -113.5, accuracyMeters = 12.0)),
            document("shared", AlertDto(survivorUid = "s", createdAt = Timestamp(2, 0),
                latitude = 53.4, longitude = -113.4, accuracyMeters = 30.0,
                locationSource = AlertDto.LOCATION_LAST_SHARED, locationRecordedAt = Timestamp(1, 0))),
            document("none", AlertDto(survivorUid = "s", createdAt = Timestamp(1, 0))),
        )

        val alerts = FirebaseTrustedAlertSource(firestore, auth).loadAlerts().associateBy { it.id }

        assertEquals(TrustedAlertLocation(53.5, -113.5, 12.0, lastShared = false, recordedAt = null), alerts["fresh"]?.location)
        assertEquals(TrustedAlertLocation(53.4, -113.4, 30.0, lastShared = true, recordedAt = 1_000L), alerts["shared"]?.location)
        assertNull(alerts["none"]?.location)
    }

    @Test fun `alerts carry the simulated satellite marker and the short message`() = runTest {
        signedIn()
        val collection = mockk<CollectionReference>()
        val query = mockk<Query>()
        val snapshot = mockk<QuerySnapshot>()
        every { firestore.collection("alerts") } returns collection
        every { collection.whereArrayContains("recipientUids", "trusted-me") } returns query
        every { query.get(Source.SERVER) } returns Tasks.forResult(snapshot)
        fun document(id: String, dto: AlertDto) = mockk<DocumentSnapshot>().also {
            every { it.id } returns id
            every { it.toObject(AlertDto::class.java) } returns dto
        }
        every { snapshot.documents } returns listOf(
            document("satellite", AlertDto(survivorUid = "s", createdAt = Timestamp(3, 0),
                via = AlertDto.VIA_SATELLITE_SIMULATED, shortMessage = "SOS")),
            document("normal", AlertDto(survivorUid = "s", createdAt = Timestamp(2, 0))),
            document("odd", AlertDto(survivorUid = "s", createdAt = Timestamp(1, 0),
                via = "carrier_pigeon", shortMessage = "  " + "x".repeat(150))),
        )

        val alerts = FirebaseTrustedAlertSource(firestore, auth).loadAlerts().associateBy { it.id }

        assertTrue(alerts["satellite"]!!.viaSimulatedSatellite)
        assertEquals("SOS", alerts["satellite"]!!.shortMessage)
        assertFalse(alerts["normal"]!!.viaSimulatedSatellite)
        assertNull(alerts["normal"]!!.shortMessage)
        assertFalse(alerts["odd"]!!.viaSimulatedSatellite)
        assertEquals(100, alerts["odd"]!!.shortMessage!!.length)
    }

    @Test fun `missing server acknowledgement endpoint is explicitly unavailable`() = runTest {
        signedIn()
        assertEquals(AlertAcknowledgementResult.Unavailable,
            FirebaseTrustedAlertSource(firestore, auth).acknowledgeAlert("alert-1"))
        verify { firestore wasNot Called }
    }

    @Test fun `acknowledgement result comes only from the injected server operation`() = runTest {
        signedIn()
        var submittedId: String? = null
        val source = FirebaseTrustedAlertSource(firestore, auth) { id ->
            submittedId = id
            AlertAcknowledgementResult.Acknowledged
        }
        assertEquals(AlertAcknowledgementResult.Acknowledged, source.acknowledgeAlert("alert-1"))
        assertEquals("alert-1", submittedId)
    }

    @Test
    fun `the callable acknowledger asks the server and reports success only when it answers`() = runTest {
        val calls = mutableListOf<Pair<String, Map<String, Any?>?>>()
        val acknowledge = callableAlertAcknowledger { name, data -> calls += name to data; mapOf("acknowledged" to true) }

        assertEquals(AlertAcknowledgementResult.Acknowledged, acknowledge("alert-1"))
        assertEquals(listOf(CloudFunctions.ACKNOWLEDGE_ALERT to mapOf("alertId" to "alert-1")), calls)

        val failing = callableAlertAcknowledger { _, _ -> throw IllegalStateException("offline") }
        assertThrows(IllegalStateException::class.java) { kotlinx.coroutines.runBlocking { failing("alert-1") } }
    }
}
