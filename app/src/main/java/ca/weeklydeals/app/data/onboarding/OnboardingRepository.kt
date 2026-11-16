package ca.weeklydeals.app.data.onboarding

import ca.weeklydeals.app.data.local.dao.OnboardingDao
import ca.weeklydeals.app.data.local.entity.OnboardingEntity
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.ProfileRepository
import kotlinx.coroutines.flow.first

/** Where staged onboarding stands (#56), plus the answers it shows again on resume. */
data class OnboardingProgress(
    val step: Int = 0,
    val finished: Boolean = false,
    val savedForLater: Boolean = false,
    val checkedDocuments: Set<String> = emptySet(),
    val documentNotes: String = "",
    val situationSummary: String = "",
)

/**
 * Staged onboarding (#56, design doc 2.7.2): progress and answers, all in the encrypted database
 * (56.3). Nothing here goes to Firebase. Read and written only while unlocked.
 */
interface OnboardingRepository {
    /**
     * The saved progress. The first time, an account that already has profile answers or contacts
     * is treated as finished, so only new accounts are guided through setup.
     */
    suspend fun load(): OnboardingProgress

    suspend fun saveProgress(progress: OnboardingProgress)

    suspend fun saveSituation(text: String)

    /** Saves the ticked documents and notes, and their readable list on the profile. */
    suspend fun saveDocuments(checked: Set<String>, notes: String)

    /** Names of the saved trusted contacts, oldest first. */
    suspend fun contactNames(): List<String>

    /** Adds a trusted contact; throws [IllegalArgumentException] for an invalid name or phone number. */
    suspend fun addContact(name: String, phone: String, relationship: String)
}

/** The documents survivors are usually asked to gather (design doc 2.7.2). */
object OnboardingDocuments {
    /** Key to the English line written to the profile's "documents to gather". */
    val LABELS: Map<String, String> = linkedMapOf(
        "id" to "ID or passport",
        "health_card" to "Health card",
        "birth_certificates" to "Birth certificates (yours and your children's)",
        "custody" to "Custody or court papers",
        "protection_order" to "Protection order",
        "immigration" to "Immigration papers",
        "bank" to "Bank cards and statements",
        "medical" to "Medical records and prescriptions",
        "lease" to "Lease, mortgage or utility bills",
    )

    /** The readable list for the profile: one ticked document per line, then the notes. */
    fun profileText(checked: Set<String>, notes: String): String {
        val lines = LABELS.filterKeys { it in checked }.values.map { "- $it" }
        val trimmed = notes.trim()
        return (if (trimmed.isEmpty()) lines else lines + trimmed).joinToString("\n")
    }
}

class RoomOnboardingRepository(
    private val dao: OnboardingDao,
    private val profiles: ProfileRepository,
    private val contacts: ContactRepository,
) : OnboardingRepository {

    override suspend fun load(): OnboardingProgress {
        val profile = profiles.get()
        val saved = dao.get() ?: OnboardingEntity(finished = hasExistingAnswers()).also { dao.upsert(it) }
        return OnboardingProgress(
            step = saved.step.coerceIn(0, LAST_STEP),
            finished = saved.finished,
            savedForLater = saved.savedForLater,
            checkedDocuments = saved.checkedDocuments.filterTo(mutableSetOf()) { it in OnboardingDocuments.LABELS },
            documentNotes = saved.documentNotes,
            situationSummary = profile?.situationSummary.orEmpty(),
        )
    }

    private suspend fun hasExistingAnswers(): Boolean {
        val profile = profiles.get()
        val answered = profile != null &&
            listOf(profile.situationSummary, profile.documentsToGather, profile.medicalInfo, profile.emergencyAddress)
                .any(String::isNotBlank)
        return answered || contacts.observeAll().first().isNotEmpty()
    }

    override suspend fun saveProgress(progress: OnboardingProgress) {
        val current = dao.get() ?: OnboardingEntity()
        dao.upsert(
            current.copy(
                step = progress.step.coerceIn(0, LAST_STEP),
                finished = progress.finished,
                savedForLater = progress.savedForLater,
            ),
        )
    }

    override suspend fun saveSituation(text: String) {
        profiles.saveOnboardingAnswers(situationSummary = text)
    }

    override suspend fun saveDocuments(checked: Set<String>, notes: String) {
        val known = checked.filterTo(mutableSetOf()) { it in OnboardingDocuments.LABELS }
        val current = dao.get() ?: OnboardingEntity()
        dao.upsert(current.copy(checkedDocuments = known, documentNotes = notes))
        profiles.saveOnboardingAnswers(documentsToGather = OnboardingDocuments.profileText(known, notes))
    }

    override suspend fun contactNames(): List<String> =
        contacts.observeAll().first().map { it.name }

    override suspend fun addContact(name: String, phone: String, relationship: String) {
        contacts.add(name = name, phoneE164 = phone, relationship = relationship)
    }

    companion object {
        const val LAST_STEP = 3
    }
}
