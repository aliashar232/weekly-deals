package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.DocumentEntity
import ca.weeklydeals.app.data.remote.dto.SharedDocDto
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class DocumentCase(val id: String, val partnerUid: String)
data class DocumentTrustedContact(val uid: String, val conversationId: String)
data class SharedDocument(val id: String, val ownerUid: String, val fileName: String,
    val mimeType: String, val category: String, val caseId: String, val path: String, val wrappedKey: String,
    /** This viewer's wrapped file key when they are a trusted contact; null for a support-case admin. */
    val trustedKey: String? = null)

class FirebaseDocumentSharing(private val functions: FirebaseFunctions, private val firestore: FirebaseFirestore,
    private val storage: FirebaseStorage, private val auth: FirebaseAuth, private val cipher: AndroidConversationMessageCipher,
    private val pairing: FirebasePairingDataSource? = null) {
    private val cases = mutableMapOf<String, DocumentCase>()
    private suspend fun call(name: String, data: Map<String, Any> = emptyMap()): Map<*, *> =
        functions.getHttpsCallable(name).call(data).await().data as? Map<*, *> ?: error("Invalid document service response")

    suspend fun createInvite(): String = call("createDocumentCaseInvite", mapOf("publicKey" to cipher.publicKeyForCurrentUser()))["code"] as? String ?: error("Missing invite")
    suspend fun acceptInvite(code: String) {
        call("acceptDocumentCaseInvite", mapOf("code" to code.trim(), "publicKey" to cipher.publicKeyForCurrentUser()))
    }
    suspend fun refreshCases(): List<DocumentCase> {
        val response = call("listDocumentCases")["cases"] as? List<*> ?: error("Invalid cases")
        val loaded = response.map { raw ->
            val row = raw as? Map<*, *> ?: error("Invalid case")
            val id = row["caseId"] as? String ?: error("Missing case id")
            val publicKey = row["partnerPublicKey"] as? String ?: error("Missing peer key")
            cipher.requireCurrentPublicKey(row["myPublicKey"] as? String ?: error("Missing device key"))
            cipher.rememberPeerKey("document-case:$id", publicKey)
            DocumentCase(id, row["partnerUid"] as? String ?: error("Missing partner"))
        }
        cases.clear(); loaded.forEach { cases[it.id] = it }
        return loaded
    }

    /** Paired contacts on either side of a pairing. Listing also remembers their message keys. */
    suspend fun trustedContacts(): List<DocumentTrustedContact> =
        pairing?.listPairings().orEmpty().map { DocumentTrustedContact(it.partnerUid, it.conversationId) }

    /** One file key per upload, wrapped once per recipient, so every recipient opens the same file. */
    suspend fun share(document: DocumentEntity, bytes: ByteArray, case: DocumentCase?,
        trusted: List<DocumentTrustedContact> = emptyList()) = withContext(Dispatchers.IO) {
        val key = DocumentTransferCipher.newKey()
        try {
            require(case != null || trusted.isNotEmpty()) { "Choose who to share with" }
            if (case != null) check(cases[case.id] == case) { "Refresh the authorized support case first" }
            val uid = auth.currentUser?.uid ?: error("Sign in to share")
            val ciphertext = DocumentTransferCipher.encrypt(document.id, bytes, key)
            val plainKey = "${document.id}:" + Base64.getEncoder().encodeToString(key)
            val data = mutableMapOf<String, Any>("docId" to document.id, "fileName" to document.fileName,
                "mimeType" to document.mimeType, "category" to document.category.name)
            if (case != null) {
                data["caseId"] = case.id
                data["wrappedKey"] = cipher.encrypt("document-case:${case.id}", plainKey)
            }
            if (trusted.isNotEmpty()) data["trustedKeys"] = trusted.associate { it.uid to cipher.encrypt(it.conversationId, plainKey) }
            val reference = storage.reference.child("shared/$uid/${document.id}")
            reference.putBytes(ciphertext, StorageMetadata.Builder().setContentType("application/octet-stream").build()).await()
            call("publishSharedDocument", data)
        } finally { key.fill(0); bytes.fill(0) }
        Unit
    }
    suspend fun revoke(id: String) { call("revokeSharedDocument", mapOf("docId" to id)) }

    suspend fun ownerSharedIds(): Set<String> {
        val uid = auth.currentUser?.uid ?: error("Sign in to verify sharing")
        return firestore.collection("sharedDocs").whereEqualTo("ownerUid", uid).get(Source.SERVER).await().documents.map { it.id }.toSet()
    }

    suspend fun sharedDocuments(): List<SharedDocument> {
        val uid = auth.currentUser?.uid ?: error("Sign in to view")
        return firestore.collection("sharedDocs").whereArrayContains("allowedUids", uid).get(Source.SERVER).await().documents.map { row ->
            val dto = requireNotNull(row.toObject(SharedDocDto::class.java))
            require(listOf(dto.ownerUid, dto.storagePath, dto.fileName).all { it.isNotBlank() })
            val trustedKey = dto.trustedKeys[uid]
            require(trustedKey != null || listOf(dto.caseId, dto.wrappedKey).all { it.isNotBlank() })
            SharedDocument(row.id, dto.ownerUid, dto.fileName, dto.mimeType, dto.category, dto.caseId, dto.storagePath, dto.wrappedKey, trustedKey)
        }
    }
    suspend fun download(document: SharedDocument): ByteArray = withContext(Dispatchers.IO) {
        check(document.path == "shared/${document.ownerUid}/${document.id}")
        val wrapped = if (document.trustedKey != null) {
            val contact = trustedContacts().firstOrNull { it.uid == document.ownerUid } ?: error("This person is no longer paired")
            cipher.decrypt(contact.conversationId, document.trustedKey)
        } else {
            check(cases.containsKey(document.caseId)) { "Refresh the authorized support case first" }
            cipher.decrypt("document-case:${document.caseId}", document.wrappedKey)
        }
        check(wrapped.startsWith("${document.id}:")) { "Document key does not match this file" }
        val key = Base64.getDecoder().decode(wrapped.substringAfter(':'))
        try {
            DocumentTransferCipher.decrypt(document.id, storage.reference.child(document.path)
                .getBytes((DocumentTransferCipher.MAX_BYTES + 29).toLong()).await(), key)
        } finally { key.fill(0) }
    }
}
