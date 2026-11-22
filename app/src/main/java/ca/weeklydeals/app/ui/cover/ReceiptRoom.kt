package ca.weeklydeals.app.ui.cover

import android.content.Context
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.firebase.FirebaseSetup
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import java.util.UUID
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

internal data class ReceiptLine(val id: String, val name: String, val cents: Int, val mode: String, val people: List<String>)
internal data class ReceiptView(val members: Map<String,String>, val lines: List<ReceiptLine>, val ends: Long)

internal fun splitCents(cents: Int, people: List<String>): Map<String,Int> =
    people.sorted().mapIndexed { i, uid -> uid to (cents / people.size + if (i < cents % people.size) 1 else 0) }.toMap()

internal class ReceiptRoom(private val auth: FirebaseAuth, private val db: FirebaseFirestore) {
    val uid get() = checkNotNull(auth.currentUser?.uid)
    private fun room(id: String) = db.collection("receiptRooms").document(id)
    suspend fun enter(alias: String, code: String?, counts: IntArray): String {
        require(alias.trim().length in 1..24)
        if (auth.currentUser == null) auth.signInAnonymously().await()
        if (code != null) {
            require(code.matches(Regex("WDR1:[a-f0-9]{32}")))
            val id = code.substringAfter(':')
            // A transaction fails offline; a delayed join must never act on the next session.
            db.runTransaction { tx -> tx.update(room(id), FieldPath.of("members", uid), alias.trim()) }.await()
            return id
        }
        require(counts.any { it > 0 })
        val id = UUID.randomUUID().toString().replace("-","")
        db.runTransaction { tx ->
            val ref = room(id)
            tx.set(ref, mapOf("host" to uid, "members" to mapOf(uid to alias.trim()), "startedAt" to FieldValue.serverTimestamp()))
            counts.forEachIndexed { i, quantity -> if (quantity > 0) {
                val p = pantry[i]
                tx.set(ref.collection("lines").document(i.toString()), mapOf("name" to "$quantity × ${p.name}",
                    "cents" to p.cents * quantity, "people" to emptyList<String>(), "mode" to "open"))
            } }
        }.await()
        return id
    }
    fun observe(id: String) = callbackFlow {
        val sub = room(id).addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
            if (err != null) close(err) else trySend(snap?.takeUnless { it.metadata.isFromCache || it.metadata.hasPendingWrites() })
        }
        awaitClose { sub.remove() }
    }.combine(callbackFlow {
        val sub = room(id).collection("lines").addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
            if (err != null) close(err) else trySend(snap?.takeUnless { it.metadata.isFromCache || it.metadata.hasPendingWrites() })
        }
        awaitClose { sub.remove() }
    }) { room, lines ->
        if (room == null || lines == null) null else {
            val names = (room.get("members") as? Map<*, *>).orEmpty().entries.associate { it.key as String to it.value as String }
            ReceiptView(names, lines.documents.map { doc ->
                ReceiptLine(doc.id, checkNotNull(doc.getString("name")), checkNotNull(doc.getLong("cents")).toInt(),
                    checkNotNull(doc.getString("mode")), (doc.get("people") as List<*>).filterIsInstance<String>())
            }, checkNotNull(room.getTimestamp("startedAt")).toDate().time + 7200000L)
        }
    }
    suspend fun claim(id: String, line: String, action: String) {
        val ref = room(id).collection("lines").document(line)
        db.runTransaction { tx ->
            val snapshot = tx.get(ref)
            val people = (snapshot.get("people") as List<*>).filterIsInstance<String>()
            val mode = snapshot.getString("mode")
            val next = if (action == "release") {
                require(uid in people)
                people - uid
            } else {
                require(action in listOf("solo","split") && uid !in people && (people.isEmpty() || (mode == "split" && action == "split")))
                people + uid
            }
            val nextMode = when { next.isEmpty() -> "open"; action == "release" -> mode; else -> action }
            tx.update(ref, mapOf("people" to next, "mode" to nextMode))
        }.await()
    }

    companion object {
        private var client: ReceiptRoom? = null
        private val mutex = Mutex()
        suspend fun connect(context: Context) = mutex.withLock {
            client ?: run {
                checkNotNull(FirebaseSetup.connect(context))
                val options = FirebaseApp.getInstance().options
                val name = "weekly-deals-grocery-guests"
                val app = FirebaseApp.getApps(context).find { it.name == name } ?: FirebaseApp.initializeApp(context, options, name)
                val auth = FirebaseAuth.getInstance(app)
                val db = FirebaseFirestore.getInstance(app)
                db.firestoreSettings = FirebaseFirestoreSettings.Builder().setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
                if (BuildConfig.FIREBASE_USE_EMULATOR) {
                    auth.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 9099)
                    db.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 8080)
                }
                ReceiptRoom(auth, db).also { client = it }
            }
        }
    }
}
