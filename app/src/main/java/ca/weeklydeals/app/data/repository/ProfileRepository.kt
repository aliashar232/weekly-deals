package ca.weeklydeals.app.data.repository

import ca.weeklydeals.app.data.local.dao.ProfileDao
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The survivor's single-row profile (design doc 3.3.3.c).
 *
 * Nothing is shared with a paired contact or an admin until the survivor marks the field as
 * shared here; `sharedFields` holds the names in [SHAREABLE_FIELDS] that may leave the device.
 */
public class ProfileRepository(
    private val profileDao: ProfileDao,
    @Suppress("unused") private val clock: Clock = System::currentTimeMillis,
) {
    private val writeLock = Mutex()

    public fun observe(): Flow<ProfileEntity?> = profileDao.observe()

    public suspend fun get(): ProfileEntity? = profileDao.get()

    /**
     * Writes the profile row, creating it if missing. [sharedFields] replaces the current set,
     * so omitting it un-shares every field. Unknown field names throw [IllegalArgumentException].
     */
    public suspend fun update(
        situationSummary: String,
        documentsToGather: String,
        medicalInfo: String,
        sharedFields: Set<String> = emptySet(),
        emergencyAddress: String? = null,
    ): ProfileEntity {
        requireShareable(sharedFields)
        require(listOf(situationSummary, documentsToGather, medicalInfo, emergencyAddress.orEmpty()).all { it.length <= 4000 }) {
            "Profile fields must be at most 4000 characters"
        }
        return writeLock.withLock {
            val current = profileDao.get() ?: ProfileEntity()
            val updated = current.copy(
                situationSummary = situationSummary,
                documentsToGather = documentsToGather,
                medicalInfo = medicalInfo,
                sharedFields = sharedFields.toSet(),
                emergencyAddress = emergencyAddress ?: current.emergencyAddress,
            )
            profileDao.upsert(updated)
            updated
        }
    }

    /**
     * Saves answers from staged onboarding (#56) without touching the other fields or what is
     * shared. A null argument leaves that field as it is. Creates the row if missing.
     */
    public suspend fun saveOnboardingAnswers(situationSummary: String? = null, documentsToGather: String? = null): ProfileEntity {
        require(listOf(situationSummary.orEmpty(), documentsToGather.orEmpty()).all { it.length <= 4000 }) {
            "Profile fields must be at most 4000 characters"
        }
        return writeLock.withLock {
            val current = profileDao.get() ?: ProfileEntity()
            val updated = current.copy(
                situationSummary = situationSummary ?: current.situationSummary,
                documentsToGather = documentsToGather ?: current.documentsToGather,
            )
            profileDao.upsert(updated)
            updated
        }
    }

    /** Marks one field of [SHAREABLE_FIELDS] as shared or private, creating the row if missing. */
    public suspend fun share(field: String, shared: Boolean) {
        requireShareable(setOf(field))
        writeLock.withLock {
            val current = profileDao.get() ?: ProfileEntity()
            val fields = if (shared) current.sharedFields + field else current.sharedFields - field
            profileDao.upsert(current.copy(sharedFields = fields))
        }
    }

    private fun requireShareable(fields: Set<String>) {
        require(SHAREABLE_FIELDS.containsAll(fields)) { "Unknown profile field" }
    }

    /** The only data permitted in a profile upload; unselected values are absent entirely. */
    public fun sharedProjection(profile: ProfileEntity): Map<String, String> = mapOf(
        FIELD_SITUATION_SUMMARY to profile.situationSummary,
        FIELD_DOCUMENTS_TO_GATHER to profile.documentsToGather,
        FIELD_MEDICAL_INFO to profile.medicalInfo,
        FIELD_EMERGENCY_ADDRESS to profile.emergencyAddress,
    ).filterKeys { it in profile.sharedFields }

    public companion object {
        public const val FIELD_SITUATION_SUMMARY: String = "situationSummary"
        public const val FIELD_DOCUMENTS_TO_GATHER: String = "documentsToGather"
        public const val FIELD_EMERGENCY_ADDRESS: String = "emergencyAddress"
        public const val FIELD_MEDICAL_INFO: String = "medicalInfo"

        /** The only names allowed in `ProfileEntity.sharedFields`. */
        public val SHAREABLE_FIELDS: Set<String> =
            setOf(FIELD_SITUATION_SUMMARY, FIELD_DOCUMENTS_TO_GATHER, FIELD_MEDICAL_INFO, FIELD_EMERGENCY_ADDRESS)
    }
}
