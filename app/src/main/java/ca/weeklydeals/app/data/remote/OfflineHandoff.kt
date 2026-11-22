package ca.weeklydeals.app.data.remote

import java.util.UUID
import java.security.MessageDigest
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class OfflinePeer(val id: String, val label: String)
data class ReceivedOffline(val id: String, val pair: String, val text: String)

class OfflineHandoff(private val cipher: AndroidConversationMessageCipher, private val pairs: FirebasePairingDataSource,
    private val account: () -> String) {
    private fun token(pair: String) = MessageDigest.getInstance("SHA-256").digest(pair.toByteArray())
        .take(12).joinToString("") { "%02x".format(it) }
    suspend fun enable(pair: String, label: String) = withContext(Dispatchers.IO) {
        val verified = pairs.prepareEntrySharing(pair)
        cipher.offlineData { book -> book.put("p:" + token(pair), JSONObject().put("pair", pair)
            .put("label", label).put("own",verified.myPublicKey).put("peer",verified.partnerPublicKey)) }
        Unit
    }
    suspend fun peers() = withContext(Dispatchers.IO) {
        val book = cipher.offlineData()
        book.keys().asSequence().filter { it.startsWith("p:") }.map { book.getJSONObject(it) }
            .map { OfflinePeer(it.getString("pair"), it.getString("label")) }.sortedBy { it.label }.toList()
    }
    private fun prepare(key: String): String {
        val record = cipher.offlineData().getJSONObject("p:" + key)
        val pair = record.getString("pair")
        check(account() in pair.split(':'))
        cipher.requireCurrentPublicKey(record.getString("own"))
        cipher.rememberPeerKey(pair, record.getString("peer"))
        return pair
    }
    suspend fun encode(peer: OfflinePeer, text: String): String = withContext(Dispatchers.IO) {
        require(text.isNotBlank() && text.toByteArray().size <= 320)
        val key = token(peer.id)
        val pair = prepare(key)
        val payload = JSONObject().put("kind","wd-offline-v1").put("from",account()).put("id",UUID.randomUUID().toString())
            .put("text",text.trim()).toString()
        "WDN1." + key + "." + cipher.encrypt(pair,payload)
    }
    suspend fun read(code: String): ReceivedOffline = withContext(Dispatchers.IO) {
        require(code.length <= 1800)
        val parts = code.split('.', limit = 3)
        require(parts.size == 3 && parts[0] == "WDN1" && parts[1].matches(Regex("[a-f0-9]{24}")))
        val pair = prepare(parts[1])
        val payload = JSONObject(cipher.decrypt(pair, parts[2]))
        check(payload.getString("kind") == "wd-offline-v1" && payload.getString("from") == pair.split(':').single { it != account() })
        val id = UUID.fromString(payload.getString("id")).toString()
        val text = payload.getString("text")
        require(text.isNotBlank() && text.toByteArray().size <= 320)
        ReceivedOffline(id, pair, text)
    }
    suspend fun save(note: ReceivedOffline) = withContext(Dispatchers.IO) {
        check(account() in note.pair.split(':'))
        cipher.offlineData { book ->
            val key = "n:" + token(note.pair) + ":" + note.id
            check(book.has(key) || book.keys().asSequence().count { it.startsWith("n:") } < 100)
            book.put(key, note.text)
        }
        Unit
    }
    suspend fun saved() = withContext(Dispatchers.IO) {
        val book = cipher.offlineData()
        book.keys().asSequence().filter { it.startsWith("n:") }.associateWith { book.getString(it) }
    }
    suspend fun remove(key: String) = withContext(Dispatchers.IO) {
        require(key.startsWith("n:") || key.startsWith("p:"))
        cipher.offlineData { it.remove(key) }
        Unit
    }
    suspend fun forget(peer: OfflinePeer) = remove("p:" + token(peer.id))
}
