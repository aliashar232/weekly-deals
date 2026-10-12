package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.support.ListenerHandle
import ca.weeklydeals.app.data.support.SupportCaseSummary
import ca.weeklydeals.app.data.support.SupportGateway
import ca.weeklydeals.app.data.support.SupportMessage
import ca.weeklydeals.app.data.support.SupportSendResult
import ca.weeklydeals.app.data.support.SupportStaffGateway
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

/**
 * Anonymous support transport (#34, design doc 3.2.5.c and 3.3.6). Writes go only through the
 * `sendSupportMessage` / `replySupportMessage` callables, which take identity from the signed-in
 * account; reads are live listeners on `supportCases`, which rules open only to admins and the
 * case's own survivor. Message text is never logged.
 */
class FirebaseSupportDataSource(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions,
) : SupportGateway, SupportStaffGateway {

    override suspend fun send(
        caseId: String?,
        clientMessageId: String,
        text: String,
        anonymous: Boolean,
        displayName: String?,
    ): SupportSendResult {
        val payload = mutableMapOf<String, Any?>(
            "caseId" to caseId,
            "clientMessageId" to clientMessageId,
            "text" to text,
            "anonymous" to anonymous,
        )
        if (!anonymous) {
            val name = displayName?.trim().orEmpty()
            require(name.isNotEmpty()) { "Enter a name or stay anonymous." }
            payload["displayName"] = name
        }
        val response = functions.getHttpsCallable(SEND).call(payload).await().data as? Map<*, *>
            ?: error("Unexpected response from the support service.")
        return SupportSendResult(
            caseId = response["caseId"] as? String ?: error("The support service did not return a case."),
            caseNumber = response["caseNumber"] as? String ?: error("The support service did not return a case number."),
        )
    }

    override suspend fun reply(caseId: String, clientMessageId: String, text: String) {
        functions.getHttpsCallable(REPLY)
            .call(mapOf("caseId" to caseId, "clientMessageId" to clientMessageId, "text" to text))
            .await()
    }

    override fun listenCases(
        onUpdate: (List<SupportCaseSummary>) -> Unit,
        onError: (Throwable) -> Unit,
    ): ListenerHandle {
        val registration = firestore.collection(FirestorePaths.SUPPORT_CASES)
            .orderBy("lastMessageAt", Query.Direction.DESCENDING)
            .limit(CASE_LIMIT)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                onUpdate(snapshot?.documents.orEmpty().mapNotNull(::toSummary))
            }
        return ListenerHandle { registration.remove() }
    }

    /**
     * Listens to the case document and its messages together. [onUpdate] fires only once both
     * listeners have delivered a first snapshot, then on every later change of either.
     */
    override fun listenCase(
        caseId: String,
        onUpdate: (SupportCaseSummary?, List<SupportMessage>) -> Unit,
        onError: (Throwable) -> Unit,
    ): ListenerHandle {
        require(caseId.isNotBlank()) { "Support case ID is blank" }
        val case = firestore.collection(FirestorePaths.SUPPORT_CASES).document(caseId)
        val state = CaseState(onUpdate)

        val caseRegistration = case.addSnapshotListener { snapshot, error ->
            if (error != null) {
                onError(error)
                return@addSnapshotListener
            }
            state.summary(snapshot?.takeIf { it.exists() }?.let(::toSummary))
        }
        val messagesRegistration = case.collection(FirestorePaths.MESSAGES)
            .orderBy("sentAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                state.messages(snapshot?.documents.orEmpty().mapNotNull(::toMessage))
            }
        return ListenerHandle {
            caseRegistration.remove()
            messagesRegistration.remove()
        }
    }

    /** Joins the two listeners' latest values; Firestore delivers both on the main thread. */
    private class CaseState(private val onUpdate: (SupportCaseSummary?, List<SupportMessage>) -> Unit) {
        private var summaryLoaded = false
        private var summary: SupportCaseSummary? = null
        private var messages: List<SupportMessage>? = null

        @Synchronized
        fun summary(value: SupportCaseSummary?) {
            summaryLoaded = true
            summary = value
            emit()
        }

        @Synchronized
        fun messages(value: List<SupportMessage>) {
            messages = value
            emit()
        }

        private fun emit() {
            val current = messages ?: return
            if (summaryLoaded) onUpdate(summary, current)
        }
    }

    private fun toSummary(document: DocumentSnapshot): SupportCaseSummary? {
        val caseNumber = document.getString("caseNumber")?.takeIf(String::isNotBlank) ?: return null
        // Server timestamps are always set by Cloud Functions; ESTIMATE covers a not-yet-synced echo.
        val lastMessageAt = document.millis("lastMessageAt") ?: document.millis("createdAt") ?: return null
        return SupportCaseSummary(
            caseId = document.id,
            caseNumber = caseNumber,
            status = document.getString("status") ?: DEFAULT_STATUS,
            displayName = document.getString("displayName")?.takeIf(String::isNotBlank),
            lastMessageAt = lastMessageAt,
        )
    }

    private fun toMessage(document: DocumentSnapshot): SupportMessage? {
        val body = document.getString("body")?.takeIf(String::isNotBlank) ?: return null
        val fromStaff = document.getBoolean("fromStaff") ?: return null
        val sentAt = document.millis("sentAt") ?: return null
        return SupportMessage(id = document.id, body = body, fromStaff = fromStaff, sentAt = sentAt)
    }

    private fun DocumentSnapshot.millis(field: String): Long? =
        runCatching { getTimestamp(field, ServerTimestampBehavior.ESTIMATE) }.getOrNull()?.toDate()?.time

    private companion object {
        const val SEND = "sendSupportMessage"
        const val REPLY = "replySupportMessage"
        const val CASE_LIMIT = 100L
        const val DEFAULT_STATUS = "open"
    }
}
