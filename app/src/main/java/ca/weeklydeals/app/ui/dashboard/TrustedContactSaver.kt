package ca.weeklydeals.app.ui.dashboard

import ca.weeklydeals.app.data.repository.ContactRepository

/**
 * Persists a trusted-contact form submission: adds a new contact when [id] is null, otherwise
 * updates the existing one. A blank email is stored as null. Throws [IllegalStateException] if the
 * contact being edited was deleted meanwhile (it is never silently re-added), and
 * [IllegalArgumentException] for invalid fields (from [ContactRepository]).
 */
suspend fun saveTrustedContact(
    repository: ContactRepository,
    id: String?,
    draft: TrustedContactDraft,
) {
    val email = draft.email.takeIf(String::isNotBlank)
    val old = id?.let { repository.get(it) }
    check(id == null || old != null) { "Contact no longer exists" }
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
