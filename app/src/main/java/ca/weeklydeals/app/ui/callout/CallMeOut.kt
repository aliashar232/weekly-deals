package ca.weeklydeals.app.ui.callout

import ca.weeklydeals.app.data.local.entity.ContactEntity

/**
 * Logic for "Need an excuse to leave?" (story 111). Plain functions so they can be tested without a
 * phone. Nothing is sent from the app: the text goes to the system messages app, where the person
 * taps send themselves.
 */
object CallMeOut {
    /** A message longer than this is cut, so the system app never gets an oversized draft. */
    const val MAX_MESSAGE_LENGTH = 300

    /**
     * The text to put in the draft: what the person typed, trimmed, or [defaultText] when it is
     * empty. Line breaks are kept; the length is capped at [MAX_MESSAGE_LENGTH].
     */
    fun buildMessage(edited: String, defaultText: String): String {
        val text = edited.trim().ifEmpty { defaultText.trim() }
        return text.take(MAX_MESSAGE_LENGTH).trimEnd()
    }

    /**
     * The `smsto:` address for [phone]: digits, and a leading plus if there was one. Returns null when
     * there are no digits at all.
     */
    fun smsUri(phone: String): String? {
        val trimmed = phone.trim()
        val digits = trimmed.filter(Char::isDigit)
        if (digits.isEmpty()) return null
        return "smsto:" + (if (trimmed.startsWith("+")) "+" else "") + digits
    }

    /**
     * The contacts that can be messaged, most trusted first (priority, then name). Contacts without
     * a usable phone number are left out.
     */
    fun rankedContacts(contacts: List<ContactEntity>): List<ContactEntity> =
        contacts.filter { smsUri(it.phoneE164) != null }
            .sortedWith(compareBy<ContactEntity> { it.priority }.thenBy { it.name.lowercase() })

    /** The chosen contact from [contacts], or null when the id is unknown or has no usable number. */
    fun selectContact(contacts: List<ContactEntity>, id: String?): ContactEntity? =
        if (id == null) null else rankedContacts(contacts).firstOrNull { it.id == id }
}
