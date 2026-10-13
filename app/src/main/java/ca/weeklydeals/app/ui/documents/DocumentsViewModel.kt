package ca.weeklydeals.app.ui.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.local.entity.DocumentEntity
import ca.weeklydeals.app.data.remote.*
import ca.weeklydeals.app.data.repository.DocumentRepository
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class DocumentPreview(val name: String, val type: String, val bytes: ByteArray)
data class DocumentsUiState(val documents: List<DocumentEntity> = emptyList(), val role: Role? = null,
    val cases: List<DocumentCase> = emptyList(), val shared: List<SharedDocument> = emptyList(),
    val busy: Boolean = false, val status: String? = null, val error: String? = null,
    val invite: String? = null, val preview: DocumentPreview? = null, val confirmedShared: Set<String> = emptySet(),
    val verifiedIds: Set<String> = emptySet())

private class SensitiveBuffer : ByteArrayOutputStream() {
    fun wipe() { buf.fill(0); reset() }
}

private class DocumentSharingUnavailable : IllegalStateException(
    "Remote document sharing is unavailable. Private imports and previews still work. A document Storage bucket and the approved sharing backend are required.",
)

private class DocumentVaultLocked : IllegalStateException("Unlock the document vault first.")

/** A null [repository] means staff mode: the local vault is never touched. */
class DocumentsViewModel(context: Context, private val repository: DocumentRepository?,
    private val sharing: FirebaseDocumentSharing?, private val currentRole: suspend () -> Role?) : ViewModel() {
    private val resolver = context.applicationContext.contentResolver
    private val mutable = MutableStateFlow(DocumentsUiState())
    val state = mutable.asStateFlow()
    private fun documentService() = sharing ?: throw DocumentSharingUnavailable()
    private fun vault() = repository ?: throw DocumentVaultLocked()
    init {
        repository?.let { vault ->
            viewModelScope.launch {
                try { vault.observeAll().collect { rows -> mutable.update { it.copy(documents = rows) } } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { mutable.update { it.copy(error = "Private storage closed. Unlock again to load documents.") } }
            }
        }
        refresh()
    }
    fun refresh() = operation("Refreshing authorized documents…") {
        closePreview()
        mutable.update { it.copy(shared = emptyList(), cases = emptyList(), verifiedIds = emptySet()) }
        val role = currentRole()
        mutable.update { it.copy(role = role) }
        if (role == Role.SURVIVOR || role == Role.ADMIN) {
            val service = documentService()
            val cases = service.refreshCases()
            val shared = if (role == Role.ADMIN) service.sharedDocuments() else emptyList()
            val confirmed = if (role == Role.SURVIVOR) service.ownerSharedIds() else emptySet()
            if (role == Role.SURVIVOR) vault().observeAll().first().forEach { row ->
                if (row.shared != (row.id in confirmed)) vault().setShared(row.id, row.id in confirmed)
            }
            val verified = if (role == Role.SURVIVOR) vault().observeAll().first().map { it.id }.toSet() else emptySet()
            mutable.update { it.copy(cases = cases, shared = shared, confirmedShared = confirmed, verifiedIds = verified) }
        }
        mutable.update { it.copy(status = "Connections refreshed. Private documents stay on this device.") }
    }
    fun createInvite() = operation("Creating support-case invite…") {
        val code = documentService().createInvite()
        mutable.update { it.copy(invite = code, status = "Give this code only to the admin you want to authorize. Pairing alone does not share documents.") }
    }
    fun acceptInvite(code: String) = operation("Accepting support-case invite…") {
        val service = documentService()
        service.acceptInvite(code)
        val cases = service.refreshCases()
        mutable.update { it.copy(cases = cases, status = "Support case paired. Refresh to view documents explicitly shared with you.") }
    }
    fun import(uri: Uri, category: DocCategory, sensitive: Boolean, done: () -> Unit) = operation("Encrypting and saving on this device…") {
        val vault = vault()
        val document = withContext(Dispatchers.IO) {
            var name = "Selected document"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.let { name = it.take(255) }
            }
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val output = SensitiveBuffer()
                val buffer = ByteArray(8192)
                try {
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        require(output.size() + read <= DocumentTransferCipher.MAX_BYTES) { "Choose a file no larger than 8 MiB" }
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                } finally { buffer.fill(0); output.wipe() }
            } ?: error("The selected file cannot be read")
            require(bytes.isNotEmpty()) { "Choose a nonempty file" }
            vault.add(name, resolver.getType(uri) ?: "application/octet-stream", bytes, category, sensitive = sensitive)
        }
        done()
        mutable.update { it.copy(verifiedIds = it.verifiedIds + document.id, status = "${document.fileName} saved encrypted and private. Nothing was uploaded.") }
    }
    fun share(id: String, case: DocumentCase) = operation("Encrypting and uploading for the selected admin…") {
        val vault = vault()
        mutable.update { it.copy(verifiedIds = it.verifiedIds - id, confirmedShared = it.confirmedShared - id) }
        val document = requireNotNull(vault.get(id))
        check(!document.shared) { "Stop the existing share before choosing another viewer" }
        require(document.sizeBytes <= DocumentTransferCipher.MAX_BYTES) { "Document exceeds the share size limit" }
        val bytes = requireNotNull(vault.read(id)) { "Document file is unavailable" }
        try { documentService().share(document, bytes, case) } finally { bytes.fill(0) }
        vault.setShared(id, true)
        mutable.update { it.copy(verifiedIds = it.verifiedIds + id, confirmedShared = it.confirmedShared + id, status = "Encrypted upload confirmed. Authorized viewer: ${case.partnerUid}") }
    }
    fun revoke(id: String) = operation("Revoking remote document access…") {
        val vault = vault()
        mutable.update { it.copy(verifiedIds = it.verifiedIds - id, confirmedShared = it.confirmedShared - id) }
        documentService().revoke(id)
        vault.setShared(id, false)
        mutable.update { it.copy(verifiedIds = it.verifiedIds + id, confirmedShared = it.confirmedShared - id, status = "Future remote access revoked. Previously downloaded copies cannot be recalled.") }
    }
    fun preview(id: String) = operation("Opening encrypted document…",
        "Cannot preview this document. Its encrypted file may be missing or damaged. Close the preview and try another file.") {
        val vault = vault()
        val row = requireNotNull(vault.get(id))
        require(row.sizeBytes <= DocumentTransferCipher.MAX_BYTES) { "Document exceeds the preview size limit" }
        val bytes = requireNotNull(vault.read(id))
        closePreview()
        mutable.update { it.copy(preview = DocumentPreview(row.fileName, row.mimeType, bytes), status = null) }
    }
    fun previewShared(document: SharedDocument) = operation("Downloading and decrypting authorized document…") {
        val service = documentService()
        service.refreshCases()
        val bytes = service.download(document)
        closePreview()
        mutable.update { it.copy(preview = DocumentPreview(document.fileName, document.mimeType, bytes), status = "Authorized encrypted download verified.") }
    }
    fun closePreview() { state.value.preview?.bytes?.fill(0); mutable.update { it.copy(preview = null) } }
    override fun onCleared() { state.value.preview?.bytes?.fill(0) }
    private fun operation(status: String,
        failureMessage: String = "Operation could not be completed. Check the file (maximum 8 MiB), signed-in account, connection and paired admin, then retry. Refresh before relying on remote sharing changes.",
        block: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, status = status, error = null) }
        viewModelScope.launch {
            try { withTimeout(30_000) { block() } }
            catch (error: CancellationException) {
                if (error !is TimeoutCancellationException) throw error
                mutable.update { it.copy(error = "Operation timed out. Remote sharing changes are not confirmed; refresh or retry before relying on them.", status = null) }
            } catch (error: Exception) {
                val message = if (error is DocumentSharingUnavailable || error is DocumentVaultLocked) error.message else failureMessage
                mutable.update { it.copy(error = message, status = null) }
            } finally { mutable.update { it.copy(busy = false) } }
        }
    }
}
