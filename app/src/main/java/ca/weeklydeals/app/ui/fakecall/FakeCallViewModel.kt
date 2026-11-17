package ca.weeklydeals.app.ui.fakecall

import androidx.lifecycle.ViewModel
import ca.weeklydeals.app.data.fakecall.FakeCallDelay
import ca.weeklydeals.app.data.fakecall.FakeCallScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FakeCallUiState(
    /** When the waiting call will ring, or null when none is scheduled. */
    val scheduledAtMillis: Long? = null,
    /** False means the call may come a little late (inexact alarm). */
    val canScheduleExact: Boolean = true,
    /** False (Android 14+) means the call shows as a heads-up notification, not full screen. */
    val canUseFullScreenIntent: Boolean = true,
    val notificationsEnabled: Boolean = true,
)

/**
 * Drives the scheduling screen (63.1). The caller name goes straight to the scheduler and is
 * not kept here; only the time of the waiting call is shown.
 */
class FakeCallViewModel(
    private val scheduler: FakeCallScheduler,
    private val canUseFullScreenIntent: () -> Boolean,
    private val notificationsEnabled: () -> Boolean,
) : ViewModel() {
    private val mutableState = MutableStateFlow(read())
    val state: StateFlow<FakeCallUiState> = mutableState.asStateFlow()

    /** Re-reads the permission switches (the user may have just changed them) and the waiting call. */
    fun refresh() {
        mutableState.value = read()
    }

    fun schedule(callerName: String, delay: FakeCallDelay) {
        if (callerName.isBlank()) return
        scheduler.schedule(callerName.trim(), delay)
        refresh()
    }

    fun cancel() {
        scheduler.cancel()
        refresh()
    }

    private fun read() = FakeCallUiState(
        scheduledAtMillis = scheduler.scheduledAtMillis(),
        canScheduleExact = scheduler.canScheduleExact(),
        canUseFullScreenIntent = canUseFullScreenIntent(),
        notificationsEnabled = notificationsEnabled(),
    )
}
