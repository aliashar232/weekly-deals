package ca.weeklydeals.app.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import ca.weeklydeals.app.data.auth.TrustedInviteException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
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

/**
 * Firestore-only pairing. Contact names, phone numbers and email stay on device.
 * Last-seen (#10) lives in server-only `presence` documents, so a trusted account reads it through
 * the `listTrustedContactPairings` callable when [functions] is available.
 */
class FirebasePairingDataSource(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cipher: AndroidConversationMessageCipher,
    private val functions: FirebaseFunctions? = null,
) {
    suspend fun createInvite(contactId: String): String {
        require(contactId.matches(CONTACT_ID)) { "The local contact ID is invalid." }
        val survivorUid = auth.currentUser?.uid ?: error("Sign in to create an invite.")
        val key = cipher.publicKeyForCurrentUser()
        val code = newInviteCode()
        val now = System.currentTimeMillis()
        firestore.collection(INVITES).document(sha256(code)).set(
            mapOf(
                "survivorUid" to survivorUid,
                "trustedUid" to "",
                "status" to "pending",
                "contactId" to contactId,
                "survivorPublicKey" to key,
                "trustedPublicKey" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "expiresAt" to Timestamp(Date(now + INVITE_TTL_MS)),
            ),
        ).await()
        return code
    }

    suspend fun acceptInvite(code: String): TrustedContactPairing {
        val trustedUid = auth.currentUser?.uid ?: error("Sign in to accept an invite.")
        val normalizedCode = normalizeCode(code)
        val key = cipher.publicKeyForCurrentUser()
        val inviteId = sha256(normalizedCode)
        val inviteRef = firestore.collection(INVITES).document(inviteId)
        val invite = inviteRef.get().await()
        check(invite.exists()) { "That invite code is invalid or expired." }
        val survivorUid = invite.getString("survivorUid") ?: error("The invite is incomplete.")
        check(survivorUid != trustedUid) { "You cannot accept your own invite." }
        val pairingId = pairingId(survivorUid, trustedUid)
        val pairingRef = firestore.collection(PAIRINGS).document(pairingId)
        val existing = pairingRef.get().await()
        if (existing.exists()) {
            val data = existing.data ?: error("The pairing is incomplete.")
            val result = data.toPairing(pairingId, trustedUid)
            return result.also {
                cipher.requireCurrentPublicKey(it.myPublicKey)
                remember(it)
            }
        }

        val survivorKey = invite.getString("survivorPublicKey") ?: error("The invite has no message key.")
        val contactId = invite.getString("contactId") ?: error("The invite is incomplete.")
        when (invite.getString("status")) {
            "pending" -> {
                val expiresAt = invite.getTimestamp("expiresAt")
                check(expiresAt != null && expiresAt.toDate().time > System.currentTimeMillis()) {
                    "That invite code has expired. Ask for a new one."
                }
                try {
                    inviteRef.update(
                        mapOf(
                            "trustedUid" to trustedUid,
                            "trustedPublicKey" to key,
                            "status" to "accepted",
                            "acceptedAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                } catch (failure: Exception) {
                    // Another device may have redeemed it moments ago. Only the same account
                    // using the same device key can safely continue after that race.
                    val latest = inviteRef.get().await()
                    if (latest.getString("status") != "accepted"
                        || latest.getString("trustedUid") != trustedUid
                        || latest.getString("trustedPublicKey") != key
                    ) throw failure
                }
            }
            "accepted" -> check(
                invite.getString("trustedUid") == trustedUid && invite.getString("trustedPublicKey") == key,
            ) { "That invite was already used by a different account or device." }
            else -> error("That invite code is invalid or expired.")
        }

        val conversationId = pairingId
        val conversationRef = firestore.collection(CONVERSATIONS).document(conversationId)
        val batch = firestore.batch()
        batch.set(
            pairingRef,
            mapOf(
                "survivorUid" to survivorUid,
                "trustedUid" to trustedUid,
                "status" to "accepted",
                "contactId" to contactId,
                "conversationId" to conversationId,
                "inviteId" to inviteId,
                "survivorPublicKey" to survivorKey,
                "trustedPublicKey" to key,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            conversationRef,
            mapOf(
                "members" to listOf(survivorUid, trustedUid),
                "kind" to "TRUSTED",
                "pairingId" to pairingId,
                "archived" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        val pairing = TrustedContactPairing(
            pairingId = pairingId,
            conversationId = conversationId,
            contactId = "",
            partnerUid = survivorUid,
            partnerPublicKey = survivorKey,
            myPublicKey = key,
        )
        return pairing.also {
            cipher.requireCurrentPublicKey(it.myPublicKey)
            remember(it)
        }
    }

    /**
     * Redeems a survivor invite while creating a new trusted account. The role document, invite
     * consumption, pairing, and conversation are one Firestore batch so a rejected code cannot
     * leave a half-created account role or pairing behind. Firestore rules validate the matching
     * after-write documents in the same batch.
     */
    suspend fun acceptInviteForTrustedSignup(code: String): TrustedContactPairing {
        val trustedUid = auth.currentUser?.uid ?: error("Sign in to accept an invite.")
        val normalizedCode = normalizeCode(code)
        val key = cipher.publicKeyForCurrentUser()
        val inviteId = sha256(normalizedCode)
        val inviteRef = firestore.collection(INVITES).document(inviteId)
        val invite = inviteRef.get().await()
        if (!invite.exists()) throw TrustedInviteException.Invalid()

        val survivorUid = invite.getString("survivorUid") ?: throw TrustedInviteException.Invalid()
        if (survivorUid == trustedUid) throw TrustedInviteException.Invalid()
        if (invite.getString("status") != "pending") throw TrustedInviteException.Invalid()
        val expiresAt = invite.getTimestamp("expiresAt")?.toDate()?.time
            ?: throw TrustedInviteException.Invalid()
        if (expiresAt <= System.currentTimeMillis()) throw TrustedInviteException.Expired()

        val survivorKey = invite.getString("survivorPublicKey") ?: throw TrustedInviteException.Invalid()
        val contactId = invite.getString("contactId") ?: throw TrustedInviteException.Invalid()
        val pairingId = pairingId(survivorUid, trustedUid)
        val conversationId = pairingId
        val userRef = firestore.collection("users").document(trustedUid)
        val pairingRef = firestore.collection(PAIRINGS).document(pairingId)
        val conversationRef = firestore.collection(CONVERSATIONS).document(conversationId)
        val batch = firestore.batch()
        batch.set(userRef, mapOf("role" to "trusted", "createdAt" to FieldValue.serverTimestamp()))
        batch.update(
            inviteRef,
            mapOf(
                "trustedUid" to trustedUid,
                "trustedPublicKey" to key,
                "status" to "accepted",
                "acceptedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            pairingRef,
            mapOf(
                "survivorUid" to survivorUid,
                "trustedUid" to trustedUid,
                "status" to "accepted",
                "contactId" to contactId,
                "conversationId" to conversationId,
                "inviteId" to inviteId,
                "survivorPublicKey" to survivorKey,
                "trustedPublicKey" to key,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            conversationRef,
            mapOf(
                "members" to listOf(survivorUid, trustedUid),
                "kind" to "TRUSTED",
                "pairingId" to pairingId,
                "archived" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()

        return TrustedContactPairing(
            pairingId = pairingId,
            conversationId = conversationId,
            contactId = "",
            partnerUid = survivorUid,
            partnerPublicKey = survivorKey,
            myPublicKey = key,
        ).also {
            cipher.requireCurrentPublicKey(it.myPublicKey)
            remember(it)
        }
    }

    /** Current authorization and keys for entry sharing, independent of last-seen Functions. */
    suspend fun sharingPairings(): List<TrustedContactPairing> {
        val uid = auth.currentUser?.uid ?: error("Sign in first.")
        return firestore.collection(PAIRINGS).whereEqualTo("survivorUid", uid)
            .get(Source.SERVER).await().documents.mapNotNull { document ->
                val data = document.data ?: return@mapNotNull null
                if (data["status"] != "accepted") return@mapNotNull null
                data.toPairing(document.id, uid)
            }
    }

    suspend fun prepareEntrySharing(pairingId: String): TrustedContactPairing {
        val uid = auth.currentUser?.uid ?: error("Sign in first.")
        val snapshot = firestore.collection(PAIRINGS).document(pairingId).get(Source.SERVER).await()
        check(snapshot.getString("status") == "accepted") { "The pairing is no longer active." }
        val pairing = checkNotNull(snapshot.data).toPairing(snapshot.id, uid)
        cipher.requireCurrentPublicKey(pairing.myPublicKey)
        remember(pairing)
        return pairing
    }

    suspend fun listPairings(): List<TrustedContactPairing> {
        val uid = auth.currentUser?.uid ?: error("Sign in to view trusted contacts.")
        val collection = firestore.collection(PAIRINGS)
        val asSurvivor = collection.whereEqualTo("survivorUid", uid).get().await()
        val asTrusted = collection.whereEqualTo("trustedUid", uid).get().await()
        val documents = (asSurvivor.documents + asTrusted.documents).distinctBy { it.id }
        val lastSeen = if (documents.any { it.getString("trustedUid") == uid }) partnerLastSeenTimes() else emptyMap()
        return documents.mapNotNull { document ->
            val data = document.data ?: return@mapNotNull null
            runCatching { data.toPairing(document.id, uid, lastSeen[document.id]) }.getOrNull()
        }.onEach {
            cipher.requireCurrentPublicKey(it.myPublicKey)
            remember(it)
        }
    }

    /**
     * Pairing id to the survivor's shared last-seen time. Without a reachable Functions backend
     * (e.g. a project without Functions deployed) nothing is shown as last seen; pairing itself
     * keeps working.
     */
    private suspend fun partnerLastSeenTimes(): Map<String, Long> {
        val callable = functions?.getHttpsCallable(LIST_PAIRINGS) ?: return emptyMap()
        val response = try {
            callable.call().await().data as? Map<*, *>
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return emptyMap()
        val rawPairings = response["pairings"] as? List<*> ?: return emptyMap()
        return rawPairings.mapNotNull { raw ->
            val pairing = raw as? Map<*, *> ?: return@mapNotNull null
            val pairingId = pairing["pairingId"] as? String ?: return@mapNotNull null
            val lastSeenAt = (pairing["partnerLastSeenAt"] as? Number)?.toLong() ?: return@mapNotNull null
            pairingId to lastSeenAt
        }.toMap()
    }

    private fun remember(pairing: TrustedContactPairing) {
        cipher.rememberPeerKey(pairing.conversationId, pairing.partnerPublicKey)
    }

    private fun Map<String, Any?>.toPairing(
        pairingId: String,
        currentUid: String,
        partnerLastSeenAt: Long? = null,
    ): TrustedContactPairing {
        val survivorUid = this["survivorUid"] as? String ?: error("Missing survivor account id.")
        val trustedUid = this["trustedUid"] as? String ?: error("Missing trusted account id.")
        val isSurvivor = currentUid == survivorUid
        check(isSurvivor || currentUid == trustedUid) { "This account is not part of the pairing." }
        return TrustedContactPairing(
            pairingId = pairingId,
            conversationId = this["conversationId"] as? String ?: error("Missing conversation id."),
            contactId = if (isSurvivor) this["contactId"] as? String ?: "" else "",
            partnerUid = if (isSurvivor) trustedUid else survivorUid,
            partnerPublicKey = this[if (isSurvivor) "trustedPublicKey" else "survivorPublicKey"] as? String
                ?: error("Missing peer message key."),
            myPublicKey = this[if (isSurvivor) "survivorPublicKey" else "trustedPublicKey"] as? String
                ?: error("Missing this device’s message key."),
            // Only the survivor's time is ever shared, and only with their trusted person.
            partnerLastSeenAt = if (isSurvivor) null else partnerLastSeenAt,
        )
    }

    private companion object {
        const val INVITES = "invites"
        const val PAIRINGS = "pairings"
        const val CONVERSATIONS = "conversations"
        const val LIST_PAIRINGS = "listTrustedContactPairings"
        const val INVITE_LENGTH = 20
        const val INVITE_TTL_MS = 24 * 60 * 60 * 1000L
        const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val CONTACT_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        val INVITE_CODE = Regex("^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{20}$")
        val random = SecureRandom()

        fun normalizeCode(value: String): String {
            val normalized = value.uppercase().replace(Regex("[\\s-]"), "")
            require(INVITE_CODE.matches(normalized)) { "Enter the 20-character invite code." }
            return normalized
        }

        fun newInviteCode(): String = buildString(INVITE_LENGTH) {
            repeat(INVITE_LENGTH) { append(INVITE_ALPHABET[random.nextInt(INVITE_ALPHABET.length)]) }
        }

        fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        fun pairingId(survivorUid: String, trustedUid: String) = "$survivorUid:$trustedUid"
    }
}
