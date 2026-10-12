package ca.weeklydeals.app.data.remote

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

/**
 * [partnerLastSeenAt] is the survivor's last unlock in UTC epoch millis (#10). The server sends it
 * only to the trusted side and only while the survivor shares last-seen; otherwise it is null.
 */
data class TrustedContactPairing(
    val pairingId: String,
    val conversationId: String,
    val contactId: String,
    val partnerUid: String,
    val partnerPublicKey: String,
    val myPublicKey: String,
    val partnerLastSeenAt: Long? = null,
)

/** Callable-only access to invite codes and accepted pairings; contact PII stays on device. */
class FirebasePairingDataSource(
    private val functions: FirebaseFunctions,
    private val cipher: AndroidConversationMessageCipher,
) {
    suspend fun createInvite(contactId: String): String {
        val key = cipher.publicKeyForCurrentUser()
        val response = functions.getHttpsCallable(CREATE_INVITE)
            .call(mapOf("contactId" to contactId, "publicKey" to key))
            .await()
            .data.asStringMap()
        return response["code"] as? String ?: error("The server did not return an invite code.")
    }

    suspend fun acceptInvite(code: String): TrustedContactPairing {
        val key = cipher.publicKeyForCurrentUser()
        val response = functions.getHttpsCallable(ACCEPT_INVITE)
            .call(mapOf("code" to code, "publicKey" to key))
            .await()
            .data.asStringMap()
        return response.toPairing(contactId = "").also {
            cipher.requireCurrentPublicKey(it.myPublicKey)
            remember(it)
        }
    }

    suspend fun listPairings(): List<TrustedContactPairing> {
        val response = functions.getHttpsCallable(LIST_PAIRINGS).call().await().data.asStringMap()
        val rawPairings = response["pairings"] as? List<*> ?: return emptyList()
        return rawPairings.mapNotNull { raw ->
            (raw as? Map<*, *>)?.entries?.associate { (key, value) -> key.toString() to value }
                ?.toPairingOrNull()
        }.onEach {
            cipher.requireCurrentPublicKey(it.myPublicKey)
            remember(it)
        }
    }

    private fun remember(pairing: TrustedContactPairing) {
        cipher.rememberPeerKey(pairing.conversationId, pairing.partnerPublicKey)
    }

    private fun Map<*, *>.toPairing(contactId: String): TrustedContactPairing = TrustedContactPairing(
        pairingId = this["pairingId"] as? String ?: error("Missing pairing id."),
        conversationId = this["conversationId"] as? String ?: error("Missing conversation id."),
        contactId = this["contactId"] as? String ?: contactId,
        partnerUid = this["partnerUid"] as? String ?: error("Missing contact account id."),
        partnerPublicKey = this["partnerPublicKey"] as? String ?: error("Missing peer message key."),
        myPublicKey = this["myPublicKey"] as? String ?: error("Missing this device’s message key."),
        partnerLastSeenAt = (this["partnerLastSeenAt"] as? Number)?.toLong(),
    )

    private fun Map<String, Any?>.toPairingOrNull(): TrustedContactPairing? = runCatching {
        toPairing(contactId = "")
    }.getOrNull()

    private fun Any?.asStringMap(): Map<String, Any?> =
        (this as? Map<*, *>)?.entries?.associate { (key, value) -> key.toString() to value }
            ?: error("Unexpected response from the pairing service.")

    private companion object {
        const val CREATE_INVITE = "createTrustedContactInvite"
        const val ACCEPT_INVITE = "acceptTrustedContactInvite"
        const val LIST_PAIRINGS = "listTrustedContactPairings"
    }
}
