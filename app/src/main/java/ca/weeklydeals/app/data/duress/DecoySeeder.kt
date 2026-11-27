package ca.weeklydeals.app.data.duress

import ca.weeklydeals.app.data.crypto.DuressConfig
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.data.repository.PreparationRepository
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Wording for the decoy space, read from string resources by the caller so the decoy is in the
 * survivor's language. Plain data, so tests can pass literals.
 */
class DecoyText(
    /** Used when the survivor did not pick contact names (setup offers editable defaults). */
    val defaultContactNames: List<String>,
    val defaultNoteTitles: List<String>,
    /** Relationship labels, used in order and cycled. */
    val relationships: List<String>,
    /** Note bodies, used in order and cycled. */
    val noteBodies: List<String>,
    val planSafePlace: String,
    val planTransport: String,
    val planNotes: String,
)

/**
 * Fills the decoy store (story 92) with harmless, believable content: a few notes, one to three
 * contacts and a finished-looking safety plan; no documents, no incidents, no messages.
 *
 * Everything goes through the repository functions, never raw entity constructors, so columns
 * added to a table by other work are filled with their normal defaults.
 *
 * Note times are 2 to 20 days before [now], never the install time, so the space does not look
 * freshly made. The store is in memory and thrown away on lock, so seeding runs on every open.
 */
class DecoySeeder(
    private val db: DealsDatabase,
    private val text: DecoyText,
    private val now: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
) {
    suspend fun seed(config: DuressConfig) {
        val chosen = config.cleaned()
        val contactNames = chosen.contactNames.ifEmpty { text.defaultContactNames }.take(DuressConfig.MAX_CONTACTS)
        val noteTitles = chosen.noteTitles.ifEmpty { text.defaultNoteTitles }.take(DuressConfig.MAX_NOTES)

        val contacts = ContactRepository(db.contactDao)
        contactNames.forEachIndexed { index, name ->
            contacts.add(
                name = name,
                phoneE164 = decoyPhone(index),
                relationship = text.relationships.cycled(index),
            )
        }

        // One distinct day offset per note, oldest first, so the list has a natural spread.
        val days = noteTitles.indices.map { random.nextInt(MIN_DAYS_AGO, MAX_DAYS_AGO + 1) }.sortedDescending()
        noteTitles.forEachIndexed { index, title ->
            val created = now() - TimeUnit.DAYS.toMillis(days[index].toLong()) - random.nextLong(TimeUnit.HOURS.toMillis(12))
            NoteRepository(db.noteDao) { created }.create(
                type = NoteType.NOTE,
                title = title,
                body = text.noteBodies.cycled(index),
            )
        }

        val preparation = PreparationRepository(db.preparationDao)
        contactNames.firstOrNull()?.let { preparation.addPlanContact(it, decoyPhone(0)) }
        preparation.savePlan(
            SafetyPlanEntity(
                safePlace = text.planSafePlace,
                supportPeople = contactNames.firstOrNull().orEmpty(),
                transport = text.planTransport,
                notes = text.planNotes,
                checkedItems = setOf("phone", "keys"),
                completed = true,
            ),
        )
    }

    private fun <T> List<T>.cycled(index: Int): T = this[index % size]

    companion object {
        const val MIN_DAYS_AGO = 2
        const val MAX_DAYS_AGO = 20

        /** 555-01xx numbers are reserved for fiction, so a decoy contact can never ring a real person. */
        fun decoyPhone(index: Int): String = "+1780555010${index % 10}"
    }
}
