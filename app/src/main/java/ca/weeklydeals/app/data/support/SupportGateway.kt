package ca.weeklydeals.app.data.support

/**
 * Anonymous support (#34, design doc 3.2.5.c and 3.3.6). A survivor's case is identified to staff
 * only by [caseNumber]; the link from case to account lives in `caseLinks`, which no app can read.
 * [displayName] is non-null only when the survivor turned anonymity off and typed a name.
 */
data class SupportCaseSummary(
    val caseId: String,
    val caseNumber: String,
    val status: String,
    val displayName: String?,
    val lastMessageAt: Long,
)

/** One message of a support case. [id] is the sender's client message id, stable across retries. */
data class SupportMessage(
    val id: String,
    val body: String,
    val fromStaff: Boolean,
    val sentAt: Long,
)

data class SupportSendResult(val caseId: String, val caseNumber: String)

/** Stops a live Firestore listener. */
fun interface ListenerHandle {
    fun remove()
}

/** The survivor's side of anonymous support. */
interface SupportGateway {
    /**
     * Sends [text] to support. When [caseId] is null the server opens a new case with a random case
     * number. [displayName] is sent only when [anonymous] is false and must then be non-blank.
     * Retrying with the same [clientMessageId] never creates a second message.
     */
    suspend fun send(
        caseId: String?,
        clientMessageId: String,
        text: String,
        anonymous: Boolean,
        displayName: String?,
    ): SupportSendResult

    /** Live updates of a case the signed-in survivor owns: its summary (null if gone) and messages by time. */
    fun listenCase(
        caseId: String,
        onUpdate: (SupportCaseSummary?, List<SupportMessage>) -> Unit,
        onError: (Throwable) -> Unit,
    ): ListenerHandle
}

/** Support staff (admin role) side: every case, newest activity first, and replies. */
interface SupportStaffGateway {
    fun listenCases(
        onUpdate: (List<SupportCaseSummary>) -> Unit,
        onError: (Throwable) -> Unit,
    ): ListenerHandle

    fun listenCase(
        caseId: String,
        onUpdate: (SupportCaseSummary?, List<SupportMessage>) -> Unit,
        onError: (Throwable) -> Unit,
    ): ListenerHandle

    /** Replies in the case's thread. Retrying with the same [clientMessageId] never duplicates. */
    suspend fun reply(caseId: String, clientMessageId: String, text: String)
}
