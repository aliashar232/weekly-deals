package ca.weeklydeals.app.data.remote

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.verify
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineHandoffTest {
    private val cipher = mockk<AndroidConversationMessageCipher>()
    private val pairs = mockk<FirebasePairingDataSource>()
    private lateinit var book: JSONObject
    private lateinit var handoff: OfflineHandoff
    private var account = SURVIVOR
    @Before fun setUp() {
        account = SURVIVOR
        book = JSONObject()
        handoff = OfflineHandoff(cipher, pairs) { account }
        every { cipher.offlineData() } answers { book }
        every { cipher.offlineData(any()) } answers {
            firstArg<((JSONObject) -> Unit)?>()?.invoke(book)
            book
        }
        every { cipher.requireCurrentPublicKey(any()) } just Runs
        every { cipher.rememberPeerKey(any(), any()) } just Runs
        coEvery { cipher.encrypt(any(), any()) } answers { secondArg() }
        coEvery { cipher.decrypt(any(), any()) } answers { secondArg() }
    }

    @Test fun `enable stores verified keys and peers are sorted by label`() = runTest {
        coEvery { pairs.prepareEntrySharing(PAIR) } returns pairing()
        handoff.enable(PAIR, "Zoe")
        preparePair("Aaron", "$SURVIVOR:other")
        book.put("n:unrelated", "saved note")

        assertEquals(listOf("Aaron", "Zoe"), handoff.peers().map { it.label })
        val record = book.getJSONObject("p:" + token(PAIR))
        assertEquals(PAIR, record.getString("pair"))
        assertEquals("own-key", record.getString("own"))
        assertEquals("peer-key", record.getString("peer"))
        coVerify(exactly = 1) { pairs.prepareEntrySharing(PAIR) }
    }

    @Test fun `encode trims text and read validates the round trip`() = runTest {
        preparePair()
        val code = handoff.encode(peer(), "  café 🍁  ")
        val parts = code.split('.', limit = 3)
        assertEquals(listOf("WDN1", token(PAIR)), parts.take(2))

        account = TRUSTED
        val received = handoff.read(code)
        assertEquals("café 🍁", received.text)
        assertEquals(PAIR, received.pair)
        assertEquals(received.id, UUID.fromString(received.id).toString())
        coVerify { cipher.encrypt(PAIR, match {
            val json = JSONObject(it)
            json.getString("kind") == "wd-offline-v1" && json.getString("from") == SURVIVOR
        }) }
        verify { cipher.requireCurrentPublicKey("own-key") }
        verify { cipher.rememberPeerKey(PAIR, "peer-key") }
    }

    @Test fun `encode accepts exactly 320 UTF-8 bytes and rejects blank or larger text`() = runTest {
        preparePair()
        assertTrue(handoff.encode(peer(), "é".repeat(160)).startsWith("WDN1."))
        rejected { handoff.encode(peer(), " \n\t") }
        rejected { handoff.encode(peer(), "é".repeat(161)) }
    }

    @Test fun `read rejects malformed envelopes before decryption`() = runTest {
        val key = token(PAIR)
        listOf("", "WDN1.$key", "WDN0.$key.payload", "WDN1.bad.payload",
            "WDN1.${key.uppercase()}.payload").forEach { code ->
            rejected { handoff.read(code) }
        }
        rejected { handoff.read("WDN1.$key." + "x".repeat(1800)) }
    }

    @Test fun `read rejects invalid payloads and notes sent by the wrong account`() = runTest {
        preparePair()
        val id = UUID.randomUUID().toString()
        fun payload(kind: String = "wd-offline-v1", from: String = TRUSTED, text: String = "note") =
            JSONObject().put("kind", kind).put("from", from).put("id", id).put("text", text).toString()
        listOf("not json", payload(kind = "other"), payload(from = SURVIVOR),
            payload(from = "stranger"), payload(text = " "), payload(text = "é".repeat(161)),
            JSONObject().put("kind", "wd-offline-v1").put("from", TRUSTED).put("id", "bad").put("text", "note").toString(),
        ).forEach { payload -> rejected { handoff.read("WDN1.${token(PAIR)}.$payload") } }
    }

    @Test fun `saved copies can be updated read deleted and pairing forgotten`() = runTest {
        preparePair()
        val note = ReceivedOffline("note-id", PAIR, "private")
        val key = "n:${token(PAIR)}:note-id"
        handoff.save(note)
        assertEquals(mapOf(key to "private"), handoff.saved())
        handoff.save(note.copy(text = "updated"))
        assertEquals("updated", handoff.saved()[key])
        handoff.remove(key)
        assertTrue(handoff.saved().isEmpty())
        handoff.forget(peer())
        assertFalse(book.has("p:" + token(PAIR)))
        rejected { handoff.remove("unrelated") }
    }

    @Test fun `save enforces pair membership and the hundred note limit`() = runTest {
        val existing = ReceivedOffline("existing", PAIR, "old")
        handoff.save(existing)
        repeat(99) { book.put("n:other-$it", "note") }
        rejected { handoff.save(ReceivedOffline("new", PAIR, "overflow")) }
        rejected { handoff.save(ReceivedOffline("new", "other:accounts", "wrong pair")) }
        handoff.save(existing.copy(text = "replacement"))
        assertEquals("replacement", handoff.saved()["n:${token(PAIR)}:existing"])
        assertEquals(100, handoff.saved().size)
    }

    private fun peer() = OfflinePeer(PAIR, "Zoe")
    private fun pairing() = TrustedContactPairing(PAIR, PAIR, "", TRUSTED, "peer-key", "own-key")
    private fun preparePair(label: String = "Zoe", pair: String = PAIR) {
        book.put("p:" + token(pair), JSONObject().put("pair", pair).put("label", label)
            .put("own", "own-key").put("peer", "peer-key"))
    }
    private suspend fun rejected(block: suspend () -> Unit) {
        assertTrue("Expected the operation to be rejected", runCatching { block() }.isFailure)
    }
    private fun token(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .take(12).joinToString("") { "%02x".format(it) }

    private companion object {
        const val SURVIVOR = "survivor"
        const val TRUSTED = "trusted"
        const val PAIR = "$SURVIVOR:$TRUSTED"
    }
}
