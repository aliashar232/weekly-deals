package ca.weeklydeals.app.ui.dashboard

import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.remote.TrustedContactPairing
import org.junit.Test
import org.junit.Assert.*

class MessagingContactsTest {
    private val contact = ContactEntity("local-id", "Morgan", "+17805551234", relationship = "Friend", pairedUid = "trusted-uid")
    private fun pairing(contactId: String, uid: String) = TrustedContactPairing("pairing", "conversation", contactId, uid, "peer-key", "my-key")
    @Test fun acceptedPairingUsesTheExistingContactId() {
        assertEquals(contact, messagingContact(pairing(contact.id, "trusted-uid"), listOf(contact)))
    }
    @Test fun trustedSideCanResolveTheExistingPairedUidWithoutOwnerLocalId() {
        assertEquals(contact, messagingContact(pairing("", "trusted-uid"), listOf(contact)))
        assertNull(messagingContact(pairing("", "other-uid"), listOf(contact)))
    }
    @Test fun phoneNumberDoesNotCreateAnAccountPairing() {
        assertNull(messagingContact(pairing("", "trusted-uid"), listOf(contact.copy(pairedUid = null))))
    }
}
