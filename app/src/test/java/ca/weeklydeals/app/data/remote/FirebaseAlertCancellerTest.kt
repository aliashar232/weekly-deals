package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.location.OpenAlert
import ca.weeklydeals.app.data.remote.dto.AlertDto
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
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseAlertCancellerTest {
    private val firestore = mockk<FirebaseFirestore>()
    private val auth = mockk<FirebaseAuth>()
    private val user = mockk<FirebaseUser>()

    @Test fun `lists only this survivor's open alerts, newest first`() = runTest {
        every { auth.currentUser } returns user
        every { user.uid } returns "survivor-me"
        val collection = mockk<CollectionReference>()
        val query = mockk<Query>()
        val snapshot = mockk<QuerySnapshot>()
        every { firestore.collection("alerts") } returns collection
        every { collection.whereEqualTo("survivorUid", "survivor-me") } returns query
        every { query.get(Source.SERVER) } returns Tasks.forResult(snapshot)
        fun document(id: String, status: String, seconds: Long) = mockk<DocumentSnapshot>().also {
            every { it.id } returns id
            every { it.toObject(AlertDto::class.java) } returns
                AlertDto(survivorUid = "survivor-me", status = status, createdAt = Timestamp(seconds, 0))
        }
        every { snapshot.documents } returns listOf(
            document("old", AlertDto.STATUS_ACTIVE, 1),
            document("seen", AlertDto.STATUS_ACKNOWLEDGED, 3),
            document("done", AlertDto.STATUS_RESOLVED, 4),
            document("gone", AlertDto.STATUS_CANCELLED, 5),
        )

        val open = FirebaseAlertCanceller(firestore, auth) { _, _ -> null }.openAlerts()

        assertEquals(listOf(OpenAlert("seen", 3_000L), OpenAlert("old", 1_000L)), open)
    }

    @Test fun `cancelling calls cancelAlert with the alert id`() = runTest {
        var called: Pair<String, Map<String, Any?>?>? = null
        val canceller = FirebaseAlertCanceller(firestore, auth) { name, data -> called = name to data; null }

        assertTrue(canceller.cancel("alert-1"))
        assertEquals("cancelAlert" to mapOf("alertId" to "alert-1"), called)
    }

    @Test fun `a failed call reports false instead of throwing`() = runTest {
        val canceller = FirebaseAlertCanceller(firestore, auth) { _, _ -> error("offline") }
        assertFalse(canceller.cancel("alert-1"))
    }
}
