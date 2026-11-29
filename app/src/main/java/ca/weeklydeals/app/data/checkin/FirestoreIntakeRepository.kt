package ca.weeklydeals.app.data.checkin

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * `intakes/{intakeId}` in Firestore (#127), guarded by firebase/firestore.rules:
 * the survivor creates an intake and may change only its safe contact, and never reads it back;
 * staff (a staffProfiles document) read the queue and triage. Rule refusals and missing documents
 * come back as null from the update calls, matching [FakeIntakeRepository].
 */
class FirestoreIntakeRepository(
    private val firestore: FirebaseFirestore,
    private val currentUid: () -> String?,
    private val now: () -> Long = System::currentTimeMillis,
) : IntakeRepository {
    private val collection get() = firestore.collection(IntakeFirestoreMapper.COLLECTION)

    /** Intakes submitted from this phone in this process, so the owner can be shown its own update without a read. */
    private val submitted = ConcurrentHashMap<String, Intake>()

    override suspend fun submit(answers: Map<Int, Answer>, ruleResult: RuleResult, safeContact: SafeContact): Intake {
        val uid = checkNotNull(currentUid()) { "Sign in to send a check-in." }
        val ref = collection.document()
        val fields = IntakeFirestoreMapper.createFields(uid, answers, ruleResult, safeContact) +
            mapOf("createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp())
        withTimeout(WRITE_TIMEOUT_MS) { ref.set(fields).await() }
        val intake = Intake(ref.id, answers.filterKeys { it in 1..10 }, ruleResult, safeContact, createdAt = now())
        submitted[ref.id] = intake
        return intake
    }

    override suspend fun updateSafeContact(intakeId: String, safeContact: SafeContact): Intake? = refusedAsNull {
        update(intakeId, mapOf("safeContact" to IntakeFirestoreMapper.safeContactFields(safeContact)))
        // The owner may not read the intake back, so return the copy this phone submitted, if any.
        submitted.computeIfPresent(intakeId) { _, old -> old.copy(safeContact = safeContact) }
    }

    override fun observeQueue(): Flow<List<Intake>> = callbackFlow {
        val registration = collection.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            trySend(snapshot?.documents.orEmpty().mapNotNull(::toIntake).sortedWith(intakeQueueOrder))
        }
        awaitClose { registration.remove() }
    }

    override suspend fun claim(intakeId: String, staffId: String): Intake? = refusedAsNull {
        update(intakeId, mapOf("status" to IntakeFirestoreMapper.statusValue(IntakeStatus.CLAIMED), "claimedBy" to staffId))
        read(intakeId)
    }

    override suspend fun setStatus(intakeId: String, status: IntakeStatus): Intake? = refusedAsNull {
        update(intakeId, mapOf("status" to IntakeFirestoreMapper.statusValue(status)))
        read(intakeId)
    }

    override suspend fun raiseTier(intakeId: String, requested: Tier): Intake? = refusedAsNull {
        val ref = collection.document(intakeId)
        withTimeout(WRITE_TIMEOUT_MS) {
            firestore.runTransaction { tx ->
                val current = toIntake(tx.get(ref)) ?: throw FirebaseFirestoreException("No intake", FirebaseFirestoreException.Code.NOT_FOUND)
                val raised = SafetyRules.raise(current.ruleResult.tier, requested)
                if (raised != current.ruleResult.tier) {
                    tx.update(ref, mapOf("tier" to IntakeFirestoreMapper.tierValue(raised), "updatedAt" to FieldValue.serverTimestamp()))
                }
            }.await()
        }
        read(intakeId)
    }

    private suspend fun update(intakeId: String, fields: Map<String, Any?>) {
        withTimeout(WRITE_TIMEOUT_MS) {
            collection.document(intakeId).update(fields + ("updatedAt" to FieldValue.serverTimestamp())).await()
        }
    }

    private suspend fun read(intakeId: String): Intake? = toIntake(collection.document(intakeId).get().await())

    private fun toIntake(doc: DocumentSnapshot): Intake? {
        val data = doc.data ?: return null
        val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: now()
        return IntakeFirestoreMapper.fromFields(doc.id, data, createdAt)
    }

    /** Rule refusals (PERMISSION_DENIED) and missing documents become null; cancellation still propagates. */
    private suspend fun <T> refusedAsNull(block: suspend () -> T?): T? = try {
        block()
    } catch (e: FirebaseFirestoreException) {
        null
    }

    private companion object {
        const val WRITE_TIMEOUT_MS = 15_000L
    }
}
