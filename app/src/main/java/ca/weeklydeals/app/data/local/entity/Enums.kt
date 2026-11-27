package ca.weeklydeals.app.data.local.entity

/** Whether a trusted contact can offer a place to stay (design doc 3.3.3.c). */
enum class SafeToStay { YES, NO, UNKNOWN }

/** How an SOS text to a contact is worded: plain alert or a pre-agreed code phrase. */
enum class SosTextStyle { PLAIN, CODE_PHRASE }

/** A user-written note, or an automatically recorded security event. */
enum class NoteType { NOTE, SECURITY_EVENT }

/** Category of an encrypted document in the vault. */
enum class DocCategory { ID, PASSPORT, MEDICAL, LEGAL, PHOTO, OTHER }

/** A conversation with a paired trusted contact, or with anonymous support. */
enum class ConversationKind { TRUSTED, ANONYMOUS_SUPPORT }

/** Delivery state of an outgoing message. */
enum class DeliveryStatus { PENDING, SENT, FAILED, UPLOADING }

/** Category of a support resource. */
enum class ResourceCategory { HOTLINE, SHELTER, LEGAL, COUNSELLING, CRISIS, CAMPUS }

/** Whether a resource ships with the app (read-only) or was added by the user. */
enum class ResourceSource { DEFAULT, USER }
