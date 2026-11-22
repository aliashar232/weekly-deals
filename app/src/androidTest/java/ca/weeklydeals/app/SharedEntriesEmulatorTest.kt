package ca.weeklydeals.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.ui.entries.LocalSharedEntries
import ca.weeklydeals.app.ui.entries.ReceivedEntries
import ca.weeklydeals.app.ui.entries.ShareEntryDialog
import ca.weeklydeals.app.ui.entries.SharingTools
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Rule
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.remote.AndroidConversationMessageCipher
import ca.weeklydeals.app.data.remote.FirebasePairingDataSource
import ca.weeklydeals.app.data.remote.FirebaseCallableInvoker
import ca.weeklydeals.app.data.remote.SharedEntry
import ca.weeklydeals.app.data.remote.SharedEntryStore
import ca.weeklydeals.app.data.remote.excerpt
import ca.weeklydeals.app.data.remote.shareableSentences
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.Source
import com.google.firebase.functions.FirebaseFunctions
import java.util.UUID
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Two independent Auth accounts and encryption keys against disposable Firebase emulators. */
@RunWith(AndroidJUnit4::class)
class SharedEntriesEmulatorTest {
    @get:Rule val ui = createComposeRule()

    @Test fun senderReviewsExactExcerptAndContactLosesItWhileViewing() {
        val host = InstrumentationRegistry.getArguments().getString("entriesFirebaseHost")
        assumeTrue("Requires isolated Firebase emulators", !host.isNullOrBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ownerApp = emulatorApp(context)
        val contactApp = emulatorApp(context)
        val display = androidx.compose.runtime.mutableStateOf(true)
        try {
            val owner = runBlocking { connect(ownerApp, checkNotNull(host)) }
            val contact = runBlocking { connect(contactApp, checkNotNull(host)) }
            val ownerUid = checkNotNull(owner.auth.uid)
            val pair = runBlocking {
                owner.firestore.collection("users").document(ownerUid)
                    .set(mapOf("role" to "survivor", "createdAt" to FieldValue.serverTimestamp())).await()
                contact.pairing.acceptInviteForTrustedSignup(owner.pairing.createInvite("fictional-friend"))
            }
            val note = SharedEntry("original", NoteType.NOTE, "Hidden title", "Private context. Please call after class.")
            val selecting = androidx.compose.runtime.mutableStateOf(true)
            ui.setContent {
                if (display.value) WeeklyDealsTheme {
                    // A continuously mounted recipient view observes the same backend as the sender.
                    androidx.compose.foundation.layout.Column {
                        CompositionLocalProvider(LocalSharedEntries provides contact.store) {
                            ReceivedEntries(pair.conversationId, ownerUid)
                        }
                        CompositionLocalProvider(LocalSharedEntries provides owner.store) { SharingTools({}) }
                    }
                    if (selecting.value) ShareEntryDialog(owner.store, note, { selecting.value = false }, {})
                }
            }
            fun awaitTag(tag: String) {
                ui.waitUntil(30_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            }
            awaitTag("chooseEntryRecipient")
            ui.onNodeWithTag("chooseEntryRecipient").performScrollTo().performClick()
            ui.onNodeWithText("Please call after class.").performScrollTo().performClick()
            ui.onNodeWithTag("previewEntrySharing").performScrollTo().performClick()
            ui.onNodeWithText("Hidden title").assertDoesNotExist()
            ui.onNodeWithText("Private context.", substring = true).assertDoesNotExist()
            ui.onNodeWithTag("confirmEntrySharing").performScrollTo().performClick()
            awaitTag("unshareEntry")
            ui.onNodeWithText("Close").performClick()
            ui.waitUntil(30_000) { ui.onAllNodesWithText(note.body.substringAfter(". ")).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("openContactAccess").performClick()
            val person = runBlocking { owner.store.accessContacts().single().name }
            ui.waitUntil(30_000) { ui.onAllNodesWithText(person).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(person).performScrollTo().performClick()
            val choice = hasText("Please call after class.") and isToggleable()
            ui.waitUntil(30_000) { ui.onAllNodes(choice).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(choice).performScrollTo().performClick()
            ui.onNodeWithTag("removeSelection").performScrollTo().performClick()
            ui.onNodeWithTag("confirmRemoveSelection").performScrollTo().performClick()
            ui.waitUntil(30_000) { ui.onAllNodesWithText("No notes or incidents are shared with this contact.").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Close").performClick()
            awaitTag("accessRemoved")
            ui.onNodeWithText("Please call after class.").assertDoesNotExist()
        } finally {
            ui.runOnIdle { display.value = false }
            ui.waitForIdle()
            ownerApp.delete()
            contactApp.delete()
        }
    }

    @Test fun pairedContactSeesSelectedEntryAndLosesAccessAfterUnshare() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val host = InstrumentationRegistry.getArguments().getString("entriesFirebaseHost")
        assumeTrue("Requires isolated Auth and Firestore emulators.", !host.isNullOrBlank())
        val emulatorHost = checkNotNull(host)
        val ownerApp = emulatorApp(instrumentation.targetContext)
        val recipientApp = emulatorApp(instrumentation.targetContext)
        try {
            runBlocking {
                withTimeout(90_000) {
                    val owner = connect(ownerApp, emulatorHost)
                    val recipient = connect(recipientApp, emulatorHost)
                    val ownerUid = checkNotNull(owner.auth.currentUser?.uid)
                    owner.firestore.collection("users").document(ownerUid).set(
                        mapOf("role" to "survivor", "createdAt" to FieldValue.serverTimestamp()),
                    ).await()
                    val invite = owner.pairing.createInvite("test-contact")
                    val pair = recipient.pairing.acceptInviteForTrustedSignup(invite)
                    val chosen = SharedEntry("chosen", NoteType.SECURITY_EVENT, "Fictional title", "Fictional private body")
                    val journal = SharedEntry("excerpt", NoteType.NOTE, "Hidden title",
                        "Hidden first sentence. Share this sentence.")
                    val preview = checkNotNull(journal.excerpt(shareableSentences(journal.body), setOf(1)))
                    val confirmed = Channel<List<SharedEntry>>(Channel.UNLIMITED)
                    val watcher = launch {
                        recipient.store.observe(pair.conversationId, ownerUid).filterNotNull().collect { confirmed.send(it) }
                    }
                    suspend fun waitFor(vararg ids: String): List<SharedEntry> {
                        while (true) {
                            val received = confirmed.receive()
                            if (received.map { it.id }.toSet() == ids.toSet()) return received
                        }
                    }
                    try {
                        waitFor()
                        owner.store.share(pair.conversationId, chosen)

                        val cloud = owner.firestore.collection("conversations").document(pair.conversationId)
                            .collection("sharedEntries").document(ownerUid).collection("entries")
                            .get(Source.SERVER).await()
                        assertEquals(listOf("chosen"), cloud.documents.map { it.id })
                        assertFalse(cloud.documents.single().getString("body").orEmpty().contains(chosen.body))
                        assertEquals(listOf(chosen), waitFor(chosen.id))

                        owner.store.share(pair.conversationId, preview)
                        val receivedExcerpt = waitFor(chosen.id, journal.id).single { it.id == journal.id }
                        assertEquals(preview, receivedExcerpt)
                        assertEquals("", receivedExcerpt.title)
                        assertEquals("Share this sentence.", receivedExcerpt.body)
                        assertTrue(receivedExcerpt.isExcerpt)
                        assertEquals(listOf(pair.conversationId), owner.store.accessContacts().map { it.conversationId })
                        val reviewed = owner.store.accessEntries(pair.conversationId)
                        assertEquals(setOf(chosen, preview), reviewed.map { it.entry }.toSet())

                        // A newer snapshot must survive a bulk removal confirmed against stale versions.
                        val replacement = chosen.copy(body = "Updated whole entry.")
                        owner.store.share(pair.conversationId, replacement)
                        assertTrue(runCatching { owner.store.unshareSelected(pair.conversationId, reviewed) }.isFailure)
                        val current = owner.store.accessEntries(pair.conversationId)
                        assertEquals(setOf(replacement, preview), current.map { it.entry }.toSet())
                        assertTrue(runCatching { recipient.store.unshareSelected(pair.conversationId, current) }.isFailure)

                        // One open observer sees the change without reopening the recipient app.
                        val onlyExcerpt = current.filter { it.id == preview.id }
                        owner.store.unshareSelected(pair.conversationId, onlyExcerpt)
                        assertEquals(listOf(replacement), waitFor(replacement.id))
                        owner.store.unshareSelected(pair.conversationId, onlyExcerpt) // Idempotent retry.
                        owner.store.share(pair.conversationId, preview)
                        waitFor(replacement.id, preview.id)
                        owner.store.unshareSelected(pair.conversationId, owner.store.accessEntries(pair.conversationId))
                        assertTrue(waitFor().isEmpty())
                        assertTrue(owner.store.accessEntries(pair.conversationId).isEmpty())
                    } finally {
                        watcher.cancelAndJoin()
                        confirmed.close()
                    }

                    // The single-entry path and existing full-deletion cleanup remain supported.
                    owner.store.share(pair.conversationId, chosen)
                    owner.store.unshare(pair.conversationId, chosen.id)
                    assertEquals(emptyList<SharedEntry>(), recipient.store.observe(pair.conversationId, ownerUid)
                        .first { it != null })
                    owner.store.share(pair.conversationId, chosen)
                    owner.store.confirmDeletion(chosen.id)
                    owner.store.confirmDeletion(chosen.id)
                    assertEquals(emptyList<SharedEntry>(), recipient.store.observe(pair.conversationId, ownerUid)
                        .first { it != null })
                }
            }
        } finally {
            ownerApp.delete()
            recipientApp.delete()
        }
    }

    @Test fun requestsPlansAndOfflineCopiesUseTheChosenPair() {
        val host = InstrumentationRegistry.getArguments().getString("entriesFirebaseHost")
        assumeTrue(!host.isNullOrBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = List(3) { emulatorApp(context) }
        try { runBlocking {
            withTimeout(120_000) {
                val clients = apps.map { connect(it, checkNotNull(host)) }
                val (owner, trusted, outsider) = clients
                owner.firestore.collection("users").document(owner.auth.uid!!).set(
                    mapOf("role" to "survivor", "createdAt" to FieldValue.serverTimestamp())).await()
                val pair = trusted.pairing.acceptInviteForTrustedSignup(owner.pairing.createInvite("test-person")).conversationId
                owner.store.helpRequests.send(pair, "Check in after class")
                val request = trusted.store.helpRequests.observe(pair).first { it.request != null }.request!!
                assertEquals("Check in after class", request.text)
                trusted.store.helpRequests.respond(pair, request.id, "accepted")
                assertEquals("accepted", owner.store.helpRequests.observe(pair).first { it.request != null }.request!!.status)
                owner.store.plans.change(pair, ca.weeklydeals.app.data.remote.PairedPlan(), "write", "Meet at noon")
                val original = trusted.store.plans.observe(pair).filterNotNull().first()
                trusted.store.plans.change(pair, original, "suggest", "Meet after class")
                val proposal = owner.store.plans.observe(pair).filterNotNull().first()
                assertEquals("Meet at noon", proposal.text)
                owner.store.plans.change(pair, proposal, "accept", "")
                assertEquals("Meet after class", trusted.store.plans.observe(pair).filterNotNull().first().text)
                assertTrue(owner.store.visibility(owner.store.accessContacts().single()).any { it.label == "Our shared plan" })
                fun handoff(c: Client) = ca.weeklydeals.app.data.remote.OfflineHandoff(
                    AndroidConversationMessageCipher(context) { c.auth.uid.orEmpty() }, c.pairing) { c.auth.uid.orEmpty() }
                handoff(owner).enable(pair, "Trusted")
                handoff(trusted).enable(pair, "Owner")
                clients.forEach { it.firestore.disableNetwork().await() }
                val sender = handoff(owner)
                val code = sender.encode(sender.peers().single(), "Bring the blue notebook")
                val receiver = handoff(trusted)
                val copy = receiver.read(code)
                assertEquals("Bring the blue notebook", copy.text)
                assertTrue(receiver.saved().isEmpty())
                receiver.save(copy)
                receiver.save(copy)
                assertEquals(listOf(copy.text), handoff(trusted).saved().values.toList())
                assertTrue(runCatching { handoff(outsider).read(code) }.isFailure)
                assertTrue(runCatching { sender.read(code) }.isFailure)
            }
        } } finally { apps.forEach { it.delete() } }
    }

    @Test fun guestsJoinAndSplitWithoutPrivateAccounts() {
        val host = InstrumentationRegistry.getArguments().getString("entriesFirebaseHost")
        assumeTrue(!host.isNullOrBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = List(2) { emulatorApp(context) }
        try { runBlocking {
            withTimeout(90_000) {
                val guests = apps.map { app ->
                    val auth = FirebaseAuth.getInstance(app).apply { useEmulator(checkNotNull(host),19099) }
                    val db = FirebaseFirestore.getInstance(app).apply {
                        firestoreSettings = FirebaseFirestoreSettings.Builder().setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
                        useEmulator(checkNotNull(host),18080)
                    }
                    ca.weeklydeals.app.ui.cover.ReceiptRoom(auth,db)
                }
                val counts = IntArray(ca.weeklydeals.app.ui.cover.pantry.size).also { it[0] = 1 }
                val (one,two) = guests
                val id = one.enter("One",null,counts)
                two.enter("Two","WDR1:" + id,counts)
                val first = one.observe(id).filterNotNull().first { it.members.size == 2 && it.lines.isNotEmpty() }
                val line = first.lines.single()
                one.claim(id,line.id,"solo")
                assertTrue(runCatching { two.claim(id,line.id,"solo") }.isFailure)
                one.claim(id,line.id,"release")
                two.claim(id,line.id,"split")
                one.claim(id,line.id,"split")
                val shared = two.observe(id).filterNotNull().first { it.lines.singleOrNull()?.people?.size == 2 }.lines.single()
                assertEquals(shared.cents,ca.weeklydeals.app.ui.cover.splitCents(shared.cents,shared.people).values.sum())
            }
        } } finally { apps.forEach { it.delete() } }
    }

    @Test fun photoCopyFlattensTheCoveredPixels() {
        val bitmap = android.graphics.Bitmap.createBitmap(20,20,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        val copy = ca.weeklydeals.app.ui.documents.applyRedactions(bitmap, listOf(android.graphics.RectF(.2f,.2f,.8f,.8f)))
        assertEquals(android.graphics.Color.BLACK,copy.getPixel(10,10))
        assertEquals(android.graphics.Color.WHITE,copy.getPixel(1,1))
        assertEquals(android.graphics.Color.WHITE,bitmap.getPixel(10,10))
        val stream = java.io.ByteArrayOutputStream()
        assertTrue(copy.compress(android.graphics.Bitmap.CompressFormat.PNG,100,stream))
        val bytes = stream.toByteArray()
        val reopened = android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)
        assertEquals(android.graphics.Color.BLACK,reopened.getPixel(10,10))
    }

    private fun emulatorApp(context: android.content.Context): FirebaseApp {
        val id = UUID.randomUUID().toString().replace("-", "")
        // Auth caches emulator clients by API key across tests in the same Android process.
        val options = FirebaseOptions.Builder().setProjectId("demo-deals")
            .setApplicationId("1:000000000000:android:" + id)
            .setApiKey("AIzaFake" + id.take(31)).build()
        return FirebaseApp.initializeApp(context, options, id)
    }

    private data class Client(
        val auth: FirebaseAuth,
        val firestore: FirebaseFirestore,
        val pairing: FirebasePairingDataSource,
        val store: SharedEntryStore,
    )

    private suspend fun connect(app: FirebaseApp, host: String): Client {
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator(host, 19099)
        val firestore = FirebaseFirestore.getInstance(app)
        firestore.firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        firestore.useEmulator(host, 18080)
        auth.createUserWithEmailAndPassword("${UUID.randomUUID()}@example.test", "test-password-123").await()
        val cipher = AndroidConversationMessageCipher(app.applicationContext) { auth.currentUser?.uid.orEmpty() }
        val pairing = FirebasePairingDataSource(firestore, auth, cipher)
        val functions = FirebaseFunctions.getInstance(app, "northamerica-northeast1")
        functions.useEmulator(host, 15001)
        return Client(auth, firestore, pairing,
            SharedEntryStore(firestore, auth, cipher, pairing, FirebaseCallableInvoker(functions)) { null })
    }
}
