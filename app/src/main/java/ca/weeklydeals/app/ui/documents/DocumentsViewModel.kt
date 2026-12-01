package ca.weeklydeals.app.ui.documents

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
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
data class DocumentsUiState(val trustedContacts: List<DocumentTrustedContact> = emptyList(), val documents: List<DocumentEntity> = emptyList(), val role: Role? = null,
    val cases: List<DocumentCase> = emptyList(), val shared: List<SharedDocument> = emptyList(),
    val busy: Boolean = false, val status: UiText? = null, val error: UiText? = null,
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
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val mutable = MutableStateFlow(DocumentsUiState())
    val state = mutable.asStateFlow()
    private fun documentService() = sharing ?: throw DocumentSharingUnavailable()
    private fun vault() = repository ?: throw DocumentVaultLocked()
    init {
        repository?.let { vault ->
            viewModelScope.launch {
                try { vault.observeAll().collect { rows -> mutable.update { it.copy(documents = rows) } } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { mutable.update { it.copy(error = UiText.Resource(R.string.hidden_docs_7cc01292)) } }
            }
        }
        refresh()
    }
    fun refresh() = operation(UiText.Resource(R.string.hidden_docs_aae54db8)) {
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
            val trusted = if (role == Role.SURVIVOR) service.trustedContacts() else emptyList()
            val verified = if (role == Role.SURVIVOR) vault().observeAll().first().map { it.id }.toSet() else emptySet()
            mutable.update { it.copy(cases = cases, shared = shared, confirmedShared = confirmed, verifiedIds = verified, trustedContacts = trusted) }
        } else if (role == Role.TRUSTED) {
            val shared = documentService().sharedDocuments()
            mutable.update { it.copy(shared = shared) }
        }
        mutable.update { it.copy(status = UiText.Resource(R.string.hidden_docs_682a4633)) }
    }
    fun createInvite() = operation(UiText.Resource(R.string.hidden_docs_0b076e44)) {
        val code = documentService().createInvite()
        mutable.update { it.copy(invite = code, status = UiText.Resource(R.string.hidden_docs_c43fc45e)) }
    }
    fun acceptInvite(code: String) = operation(UiText.Resource(R.string.hidden_docs_475a0399)) {
        val service = documentService()
        service.acceptInvite(code)
        val cases = service.refreshCases()
        mutable.update { it.copy(cases = cases, status = UiText.Resource(R.string.hidden_docs_d9b9a574)) }
    }
    fun import(uri: Uri, category: DocCategory, sensitive: Boolean, done: () -> Unit) = operation(UiText.Resource(R.string.hidden_docs_87cc0962)) {
        val vault = vault()
        val document = withContext(Dispatchers.IO) {
            var name = appContext.getString(R.string.hidden_selected_document)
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
        mutable.update { it.copy(verifiedIds = it.verifiedIds + document.id, status = UiText.Resource(R.string.hidden_document_saved, listOf(document.fileName))) }
    }
    fun share(id: String, case: DocumentCase?, trusted: List<DocumentTrustedContact> = emptyList()) = operation(UiText.Resource(R.string.hidden_docs_65980708)) {
        val vault = vault()
        mutable.update { it.copy(verifiedIds = it.verifiedIds - id, confirmedShared = it.confirmedShared - id) }
        val document = requireNotNull(vault.get(id))
        check(!document.shared) { "Stop the existing share before choosing another viewer" }
        require(document.sizeBytes <= DocumentTransferCipher.MAX_BYTES) { "Document exceeds the share size limit" }
        val bytes = requireNotNull(vault.read(id)) { "Document file is unavailable" }
        try { documentService().share(document, bytes, case, trusted) } finally { bytes.fill(0) }
        vault.setShared(id, true)
        mutable.update { it.copy(verifiedIds = it.verifiedIds + id, confirmedShared = it.confirmedShared + id, status = UiText.Resource(R.string.hidden_document_share_confirmed, listOf((listOfNotNull(case?.partnerUid) + trusted.map { it.uid.takeLast(4) }).joinToString()))) }
    }
    fun revoke(id: String) = operation(UiText.Resource(R.string.hidden_docs_13f7a625)) {
        val vault = vault()
        mutable.update { it.copy(verifiedIds = it.verifiedIds - id, confirmedShared = it.confirmedShared - id) }
        documentService().revoke(id)
        vault.setShared(id, false)
        mutable.update { it.copy(verifiedIds = it.verifiedIds + id, confirmedShared = it.confirmedShared - id, status = UiText.Resource(R.string.hidden_docs_422260cf)) }
    }
    /**
     * Deletes a document (#117, design doc 3.3.3.e): a shared copy is revoked online first, so a
     * failed revoke keeps the phone copy and nothing is left behind in the cloud; then the
     * encrypted file and the row are removed.
     */
    fun delete(id: String) = operation(UiText.Resource(R.string.documents_deleting),
        UiText.Resource(R.string.documents_delete_failed)) {
        val vault = vault()
        val document = vault.get(id) ?: return@operation
        if (document.shared || id in state.value.confirmedShared) documentService().revoke(id)
        vault.delete(id)
        mutable.update { it.copy(verifiedIds = it.verifiedIds - id, confirmedShared = it.confirmedShared - id,
            status = UiText.Resource(R.string.documents_deleted)) }
    }
    fun saveRedacted(bitmap: android.graphics.Bitmap) = operation(UiText.Resource(R.string.hidden_docs_87cc0962)) {
        check(currentRole() == Role.SURVIVOR)
        val document = withContext(Dispatchers.IO) {
            val buffer = SensitiveBuffer()
            try {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, buffer))
                vault().add("Redacted photo.png", "image/png", buffer.toByteArray(), DocCategory.PHOTO, sensitive = true)
            } finally { buffer.wipe() }
        }
        closePreview()
        mutable.update { it.copy(verifiedIds = it.verifiedIds + document.id,
            status = UiText.Resource(R.string.hidden_document_saved, listOf(document.fileName))) }
    }

    fun preview(id: String) = operation(UiText.Resource(R.string.hidden_docs_90502d01),
        UiText.Resource(R.string.hidden_document_preview_failed)) {
        val vault = vault()
        val row = requireNotNull(vault.get(id))
        require(row.sizeBytes <= DocumentTransferCipher.MAX_BYTES) { "Document exceeds the preview size limit" }
        val bytes = requireNotNull(vault.read(id))
        closePreview()
        mutable.update { it.copy(preview = DocumentPreview(row.fileName, row.mimeType, bytes), status = null) }
    }
    fun previewShared(document: SharedDocument) = operation(UiText.Resource(R.string.hidden_docs_ed6bbd8c)) {
        val service = documentService()
        if (document.trustedKey == null) service.refreshCases()
        val bytes = service.download(document)
        closePreview()
        mutable.update { it.copy(preview = DocumentPreview(document.fileName, document.mimeType, bytes), status = UiText.Resource(R.string.hidden_docs_a132aa76)) }
    }
    /** Shows a problem that happened outside the vault, such as a refused camera permission (#117). */
    fun showError(message: UiText) = mutable.update { it.copy(error = message, status = null) }
    fun closePreview() { state.value.preview?.bytes?.fill(0); mutable.update { it.copy(preview = null) } }
    override fun onCleared() { state.value.preview?.bytes?.fill(0) }
    private fun operation(status: UiText,
        failureMessage: UiText = UiText.Resource(R.string.hidden_docs_1b62cb5f),
        block: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, status = status, error = null) }
        viewModelScope.launch {
            try { withTimeout(30_000) { block() } }
            catch (error: CancellationException) {
                if (error !is TimeoutCancellationException) throw error
                mutable.update { it.copy(error = UiText.Resource(R.string.hidden_docs_f4e307fc), status = null) }
            } catch (error: Exception) {
                val message = when (error) {
                    is DocumentSharingUnavailable -> UiText.Resource(R.string.hidden_document_sharing_unavailable)
                    is DocumentVaultLocked -> UiText.Resource(R.string.hidden_document_vault_locked)
                    else -> failureMessage
                }
                mutable.update { it.copy(error = message, status = null) }
            } finally { mutable.update { it.copy(busy = false) } }
        }
    }
}
