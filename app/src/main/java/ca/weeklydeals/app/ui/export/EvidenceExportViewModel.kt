package ca.weeklydeals.app.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.export.EvidenceExportTooLarge
import ca.weeklydeals.app.data.export.EvidenceSelection
import ca.weeklydeals.app.data.export.NoEvidenceEntries
import ca.weeklydeals.app.data.export.SharedEvidencePdf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class EvidenceExportError { PIN_FORMAT, WRONG_PIN, VERIFY_FAILED, EMPTY, TOO_LARGE, EXPORT_FAILED, SHARE_FAILED }
data class EvidenceExportState(val busy: Boolean = false, val error: EvidenceExportError? = null, val pdf: SharedEvidencePdf? = null)

/** PINs never enter state or saved-state bundles. A fresh check is required for each export. */
class EvidenceExportViewModel(
    private val verifyPin: suspend (String) -> Boolean,
    private val createPdf: suspend (EvidenceSelection) -> SharedEvidencePdf,
    private val discard: (SharedEvidencePdf) -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(EvidenceExportState())
    val state = mutableState.asStateFlow()
    private var work: Job? = null

    fun submit(pin: String, selection: EvidenceSelection) {
        if (state.value.busy || state.value.pdf != null) return
        if (!AuthManager.isValidPin(pin)) {
            mutableState.value = EvidenceExportState(error = EvidenceExportError.PIN_FORMAT)
            return
        }
        mutableState.value = EvidenceExportState(busy = true)
        work = viewModelScope.launch {
            var created: SharedEvidencePdf? = null
            var delivered = false
            try {
                val verified = try { verifyPin(pin) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    mutableState.value = EvidenceExportState(error = EvidenceExportError.VERIFY_FAILED)
                    return@launch
                }
                ensureActive()
                if (!verified) {
                    mutableState.value = EvidenceExportState(error = EvidenceExportError.WRONG_PIN)
                    return@launch
                }
                created = createPdf(selection)
                ensureActive()
                mutableState.value = EvidenceExportState(pdf = created)
                delivered = true
            } catch (e: CancellationException) { throw e }
              catch (_: NoEvidenceEntries) { mutableState.value = EvidenceExportState(error = EvidenceExportError.EMPTY) }
              catch (_: EvidenceExportTooLarge) { mutableState.value = EvidenceExportState(error = EvidenceExportError.TOO_LARGE) }
              catch (_: Exception) { mutableState.value = EvidenceExportState(error = EvidenceExportError.EXPORT_FAILED) }
            finally { if (!delivered) created?.let(discard) }
        }
    }

    /** Transfer the approved PDF to Android before navigation/background locking disposes this page. */
    fun takeForSharing(): SharedEvidencePdf? {
        val pdf = state.value.pdf ?: return null
        mutableState.value = EvidenceExportState()
        return pdf
    }

    fun shareFailed(pdf: SharedEvidencePdf) {
        discard(pdf)
        mutableState.value = EvidenceExportState(error = EvidenceExportError.SHARE_FAILED)
    }

    fun close() {
        work?.cancel()
        work = null
        state.value.pdf?.let(discard)
        mutableState.value = EvidenceExportState()
    }

    override fun onCleared() { close() }
}
