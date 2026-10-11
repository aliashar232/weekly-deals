package ca.weeklydeals.app.ui.dashboard

import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.remote.TrustedContactPairing

/** Local details label server-verified conversations; a phone number alone never grants access. */
fun messagingContact(pairing: TrustedContactPairing, contacts: List<ContactEntity>): ContactEntity? =
    contacts.firstOrNull { it.id == pairing.contactId }
        ?: contacts.firstOrNull { it.pairedUid == pairing.partnerUid }
