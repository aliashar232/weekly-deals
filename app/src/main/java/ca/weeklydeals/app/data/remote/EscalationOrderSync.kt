package ca.weeklydeals.app.data.remote

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.local.entity.ContactEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Keeps the server's copy of the survivor's contact ranking (45.1) in step with the phone, so an
 * alert can go to the first contact and move down the list when nobody acknowledges it (45.2).
 *
 * The ranking itself lives in the encrypted local database, so it is sent whenever it changes
 * while the hidden app is unlocked: only paired contacts, as their account uids, in priority
 * order. Nothing else about a contact leaves the phone. Only the server can read the copy.
 *
 * Sending is best effort. If it fails (offline, signed out), the next change or the next unlock
 * sends it again; until then the server uses the ranking it last saved, and with none at all an
 * alert goes to every paired contact at once.
 */
class EscalationOrderSync(
    private val invoker: CallableInvoker,
    private val isSignedIn: () -> Boolean,
) {
    /** Sends the ranking from [contacts] each time it changes, until cancelled. */
    suspend fun syncFrom(contacts: Flow<List<ContactEntity>>) {
        contacts.map(::rankedPairedUids).distinctUntilChanged().collectLatest { order ->
            delay(SETTLE_MS) // a drag to reorder changes the list several times
            if (!isSignedIn()) return@collectLatest
            try {
                invoker.call(CloudFunctions.SET_ESCALATION_ORDER, mapOf("order" to order))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) Log.w(TAG, "setEscalationOrder failed: ${e::class.simpleName}")
            }
        }
    }

    companion object {
        /** Wait this long for the ranking to settle before sending it. */
        const val SETTLE_MS = 1_000L

        private const val TAG = "EscalationOrderSync"

        /** The paired contacts' uids, most important first: the same order as the contacts list. */
        fun rankedPairedUids(contacts: List<ContactEntity>): List<String> =
            contacts.sortedWith(compareBy(ContactEntity::priority, ContactEntity::name))
                .mapNotNull { contact -> contact.pairedUid?.takeIf { it.isNotBlank() } }
                .distinct()
    }
}
