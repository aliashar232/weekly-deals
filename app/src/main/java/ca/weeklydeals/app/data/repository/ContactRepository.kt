package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.ContactDao
import ca.weeklydeals.app.data.local.entity.ContactEntity
import ca.weeklydeals.app.data.local.entity.SafeToStay
import ca.weeklydeals.app.data.auth.AuthManager
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Trusted contacts (design doc 3.3.3.c, backlog #1/#32/#33).
 *
 * The phone number and private note never leave the device; only the paired uid, set once a
 * contact accepts an invite, is ever shared with the backend.
 */
public class ContactRepository(
    private val contactDao: ContactDao,
    @Suppress("unused") private val clock: Clock = System::currentTimeMillis,
) {
    public fun observeAll(): Flow<List<ContactEntity>> = contactDao.observeAll()

    public fun observe(id: String): Flow<ContactEntity?> = contactDao.observeById(id)

    public suspend fun get(id: String): ContactEntity? = contactDao.get(id)

    /**
     * Adds a new contact with a random UUID id. [phoneE164] must be E.164 (`+` then 8–15
     * digits), otherwise [IllegalArgumentException] is thrown. A null [priority] places the
     * contact after every existing one.
     */
    public suspend fun add(
        name: String,
        phoneE164: String,
        relationship: String,
        email: String? = null,
        privateNote: String = "",
        safeToStay: SafeToStay = SafeToStay.UNKNOWN,
        priority: Int? = null,
        codePhrase: String? = null,
        sosRecipient: Boolean = false,
    ): ContactEntity {
        validateFields(name, phoneE164, relationship, email)
        val phone = requireE164(phoneE164)
        val contact = ContactEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            phoneE164 = phone,
            email = email?.trim()?.takeIf(String::isNotEmpty),
            relationship = relationship.trim(),
            privateNote = privateNote,
            safeToStay = safeToStay,
            priority = priority ?: nextPriority(),
            codePhrase = codePhrase,
            sosRecipient = sosRecipient,
        )
        contactDao.upsert(contact)
        return contact
    }

    /**
     * Saves changes to an existing contact. The id must already exist; this never creates a
     * contact, so an unknown id throws [IllegalArgumentException], as does a non-E.164 phone.
     */
    public suspend fun update(contact: ContactEntity) {
        validateFields(contact.name, contact.phoneE164, contact.relationship, contact.email)
        val phone = requireE164(contact.phoneE164)
        require(contactDao.updateExisting(contact.copy(phoneE164 = phone, name = contact.name.trim(),
            relationship = contact.relationship.trim(), email = contact.email?.trim()?.takeIf(String::isNotEmpty))) == 1) {
            "Unknown contact"
        }
    }

    public suspend fun remove(id: String): Unit = contactDao.delete(id)

    /** Records (or clears, with null) the backend uid of the paired contact. */
    public suspend fun setPaired(id: String, pairedUid: String?): Unit =
        contactDao.setPairedUid(id, pairedUid)

    public suspend fun sosRecipients(): List<ContactEntity> = contactDao.sosRecipients()

    private suspend fun nextPriority(): Int =
        (contactDao.observeAll().first().maxOfOrNull { it.priority } ?: -1) + 1

    private fun requireE164(phone: String): String {
        val trimmed = phone.trim()
        require(E164.matches(trimmed)) { "Phone number must be in E.164 format" }
        return trimmed
    }

    public companion object {
        private val E164 = Regex("^\\+[1-9][0-9]{7,14}$")
        public fun validPhone(phone: String): Boolean = E164.matches(phone.trim())
        public fun validEmail(email: String?): Boolean = email.isNullOrBlank() ||
            AuthManager.isValidEmail(email)

        public fun validateFields(name: String, phone: String, relationship: String, email: String?) {
            require(name.isNotBlank() && relationship.isNotBlank()) { "Name and relationship are required" }
            require(validPhone(phone)) { "Phone number must be in E.164 format" }
            require(validEmail(email)) { "Enter a valid email address" }
        }
    }
}
