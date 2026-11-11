package ca.weeklydeals.app.ui.cover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.cart.CartRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The cover app's cart (backlog #54). A storage failure leaves the cart empty or unchanged and
 * never crashes the cover, which must never look broken.
 */
class CartViewModel(private val repository: CartRepository) : ViewModel() {

    /** Quantity per ASIN, oldest line first. */
    val quantities: StateFlow<Map<String, Int>> = repository.lines
        .map { lines -> lines.associate { it.asin to it.quantity } }
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    fun add(asin: String) = quietly { repository.add(asin) }

    fun decrease(asin: String) = quietly {
        val current = quantities.value[asin] ?: return@quietly
        repository.setQuantity(asin, current - 1)
    }

    fun remove(asin: String) = quietly { repository.remove(asin) }

    private fun quietly(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Nothing is shown or logged: the cart simply stays as it was.
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
