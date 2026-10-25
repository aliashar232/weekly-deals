package ca.weeklydeals.app.ui.wallet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

enum class WalletActionFeedback { INVALID_AMOUNT, ADDED, ERROR }
data class WalletUiState(
    val snapshot: WalletSnapshot = WalletSnapshot(),
    val loading: Boolean = true,
    val loadError: Boolean = false,
    val amount: String = "",
    val adding: Boolean = false,
    val feedback: WalletActionFeedback? = null,
)

class WalletViewModel(private val gateway: WalletGateway) : ViewModel() {
    private val mutableState = MutableStateFlow(WalletUiState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var addJob: Job? = null

    init { refresh() }

    fun refresh() {
        if (loadJob?.isActive == true || addJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            mutableState.update { it.copy(loading = true, loadError = false) }
            try {
                val snapshot = withTimeout(15_000L) { gateway.load() }
                mutableState.update { it.copy(snapshot = snapshot) }
            } catch (cancelled: CancellationException) {
                if (cancelled !is TimeoutCancellationException) throw cancelled
                mutableState.update { it.copy(loadError = true) }
            } catch (_: Exception) {
                mutableState.update { it.copy(loadError = true) }
            } finally {
                mutableState.update { it.copy(loading = false) }
            }
        }
    }

    fun setAmount(amount: String) {
        if (state.value.adding) return
        mutableState.update { it.copy(amount = amount.take(12), feedback = null) }
    }

    fun addTestFunds() {
        if (state.value.loading || state.value.loadError || addJob?.isActive == true) return
        val cents = parseSandboxAmount(state.value.amount)
        if (cents == null) {
            mutableState.update { it.copy(feedback = WalletActionFeedback.INVALID_AMOUNT) }
            return
        }
        addJob = viewModelScope.launch {
            mutableState.update { it.copy(adding = true, feedback = null) }
            try {
                val snapshot = withTimeout(15_000L) { gateway.addSandboxFunds(cents) }
                mutableState.update { it.copy(snapshot = snapshot, amount = "", feedback = WalletActionFeedback.ADDED) }
            } catch (cancelled: CancellationException) {
                if (cancelled !is TimeoutCancellationException) throw cancelled
                mutableState.update { it.copy(feedback = WalletActionFeedback.ERROR) }
            } catch (_: Exception) {
                mutableState.update { it.copy(feedback = WalletActionFeedback.ERROR) }
            } finally {
                mutableState.update { it.copy(adding = false) }
            }
        }
    }
}

internal fun parseSandboxAmount(value: String): Long? {
    val normalized = value.trim().replace(',', '.')
    if (!Regex("^[0-9]{1,6}(\\.[0-9]{1,2})?$").matches(normalized)) return null
    val cents = runCatching { BigDecimal(normalized).movePointRight(2).longValueExact() }.getOrNull()
    return cents?.takeIf { it in 1..MAX_SANDBOX_ADD_CENTS }
}
