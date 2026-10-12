package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.trusted.SupportedPerson
import com.google.android.gms.tasks.Tasks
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
        val functions = mockk<FirebaseFunctions>()
        val callable = mockk<HttpsCallableReference>()
        val cipher = mockk<AndroidConversationMessageCipher>(relaxUnitFun = true)
        fun raw(id: String, vararg extra: Pair<String, Any?>) = mapOf<String, Any?>(
            "pairingId" to id,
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

        val pairings = FirebasePairingDataSource(functions, cipher).listPairings()

        assertEquals(
            listOf(
                "int" to 1_234L,
                "long" to 1_700_000_000_000L,
                "double" to 42L,
                "null" to null,
                "absent" to null,
                "text" to null,
            ),
            pairings.map { it.pairingId to it.partnerLastSeenAt },
        )
    }
}
