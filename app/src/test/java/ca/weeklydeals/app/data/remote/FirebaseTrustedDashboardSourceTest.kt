package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.trusted.SupportedPerson
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.HttpsCallableReference
import com.google.firebase.functions.HttpsCallableResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FirebaseTrustedDashboardSourceTest {

    private val pairing = mockk<FirebasePairingDataSource>()
    private val profileSharing = mockk<ProfileSharing>()
    private val source = FirebaseTrustedDashboardSource(pairing, profileSharing)

    private fun pairing(id: String, partnerUid: String, lastSeenAt: Long?) = TrustedContactPairing(
        pairingId = id,
        conversationId = "conv-$id",
        contactId = "",
        partnerUid = partnerUid,
        partnerPublicKey = "peer-key",
        myPublicKey = "my-key",
        partnerLastSeenAt = lastSeenAt,
    )

    @Test
    fun `shared fields attach only to the matching survivor and last seen comes from the pairing`() = runTest {
        coEvery { pairing.listPairings() } returns listOf(
            pairing("p-1", "survivor-a", lastSeenAt = 5_000L),
            pairing("p-2", "survivor-b", lastSeenAt = null),
        )
        coEvery { profileSharing.loadShared() } returns listOf(
            SharedProfile("survivor-a", mapOf("medicalInfo" to "Asthma")),
            SharedProfile("someone-else", mapOf("situationSummary" to "Not for this account")),
        )

        assertEquals(
            listOf(
                SupportedPerson("p-1", "conv-p-1", "survivor-a", 5_000L, mapOf("medicalInfo" to "Asthma")),
                SupportedPerson("p-2", "conv-p-2", "survivor-b", null, emptyMap()),
            ),
            source.loadSupportedPeople(),
        )
    }

    @Test
    fun `no pairings means no supported people`() = runTest {
        coEvery { pairing.listPairings() } returns emptyList()
        coEvery { profileSharing.loadShared() } returns emptyList()

        assertEquals(emptyList<SupportedPerson>(), source.loadSupportedPeople())
    }

    @Test
    fun `pairing list parses partnerLastSeenAt as a number or null`() = runTest {
        val me = "trusted-me"
        val functions = mockk<FirebaseFunctions>()
        val callable = mockk<HttpsCallableReference>()
        val cipher = mockk<AndroidConversationMessageCipher>(relaxed = true)
        val auth = mockk<FirebaseAuth>()
        val user = mockk<FirebaseUser>()
        every { auth.currentUser } returns user
        every { user.uid } returns me
        val ids = listOf("int", "long", "double", "null", "absent", "text")
        fun pairingId(id: String) = "survivor-$id:$me"
        val documents = ids.map { id ->
            mockk<DocumentSnapshot>().also { document ->
                every { document.id } returns pairingId(id)
                every { document.getString("trustedUid") } returns me
                every { document.data } returns mapOf(
                    "survivorUid" to "survivor-$id",
                    "trustedUid" to me,
                    "status" to "active",
                    "contactId" to "contact-$id",
                    "conversationId" to "conv-$id",
                    "survivorPublicKey" to "peer-key",
                    "trustedPublicKey" to "my-key",
                )
            }
        }
        val firestore = mockk<FirebaseFirestore>()
        val collection = mockk<CollectionReference>()
        val survivorQuery = mockk<Query>()
        val trustedQuery = mockk<Query>()
        val emptySnapshot = mockk<QuerySnapshot>()
        val trustedSnapshot = mockk<QuerySnapshot>()
        every { firestore.collection("pairings") } returns collection
        every { collection.whereEqualTo("survivorUid", me) } returns survivorQuery
        every { collection.whereEqualTo("trustedUid", me) } returns trustedQuery
        every { survivorQuery.get() } returns Tasks.forResult(emptySnapshot)
        every { trustedQuery.get() } returns Tasks.forResult(trustedSnapshot)
        every { emptySnapshot.documents } returns emptyList()
        every { trustedSnapshot.documents } returns documents
        fun raw(id: String, vararg extra: Pair<String, Any?>) = mapOf<String, Any?>(
            "pairingId" to pairingId(id),
            "conversationId" to "conv-$id",
            "partnerUid" to "survivor-$id",
            "partnerPublicKey" to "peer-key",
            "myPublicKey" to "my-key",
        ) + extra
        // `HttpsCallableResult.data` is a @JvmField, so MockK cannot stub it; its constructor is
        // Kotlin-internal but public in bytecode, so build a real result reflectively.
        val result = HttpsCallableResult::class.java.getConstructor(Any::class.java).newInstance(
            mapOf(
                "pairings" to listOf(
                    raw("int", "partnerLastSeenAt" to 1_234),
                    raw("long", "partnerLastSeenAt" to 1_700_000_000_000L),
                    raw("double", "partnerLastSeenAt" to 42.0),
                    raw("null", "partnerLastSeenAt" to null),
                    raw("absent"),
                    raw("text", "partnerLastSeenAt" to "yesterday"),
                ),
            ),
        )
        every { functions.getHttpsCallable("listTrustedContactPairings") } returns callable
        every { callable.call() } returns Tasks.forResult(result)

        val pairings = FirebasePairingDataSource(firestore, auth, cipher, functions).listPairings()

        assertEquals(
            listOf(
                pairingId("int") to 1_234L,
                pairingId("long") to 1_700_000_000_000L,
                pairingId("double") to 42L,
                pairingId("null") to null,
                pairingId("absent") to null,
                pairingId("text") to null,
            ),
            pairings.map { it.pairingId to it.partnerLastSeenAt },
        )
    }
}
