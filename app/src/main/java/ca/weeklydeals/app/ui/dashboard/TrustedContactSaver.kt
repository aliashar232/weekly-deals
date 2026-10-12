package ca.weeklydeals.app.ui.dashboard

import ca.weeklydeals.app.data.repository.ContactRepository

/**
 * Persists a trusted-contact form submission: adds a new contact when [id] is null or unknown,
 * otherwise updates the existing one. A blank email is stored as null. Throws
 * [IllegalArgumentException] for a non-E.164 phone number (from [ContactRepository]).
 */
suspend fun saveTrustedContact(
    repository: ContactRepository,
    id: String?,
    draft: TrustedContactDraft,
) {
    val email = draft.email.takeIf(String::isNotBlank)
    val old = id?.let { repository.get(it) }
    if (old == null) {
        repository.add(
            name = draft.name,
            phoneE164 = draft.phoneE164,
            relationship = draft.relationship,
            email = email,
            privateNote = draft.privateNote,
            safeToStay = draft.safeToStay,
            sosRecipient = draft.sosRecipient,
        )
    } else {
        repository.update(
            old.copy(
                name = draft.name,
                phoneE164 = draft.phoneE164,
                relationship = draft.relationship,
                email = email,
                privateNote = draft.privateNote,
                safeToStay = draft.safeToStay,
                sosRecipient = draft.sosRecipient,
            ),
        )
    }
}
