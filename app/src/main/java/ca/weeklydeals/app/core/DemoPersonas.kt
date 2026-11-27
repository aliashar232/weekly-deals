package ca.weeklydeals.app.core

import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.NoteRepository
import ca.weeklydeals.app.data.repository.PreparationRepository
import ca.weeklydeals.app.data.weather.CoverVariant
import java.util.UUID
import kotlinx.coroutines.flow.first

/**
 * Demo personas (story #104), for debug builds only: one tap fills the hidden space with a
 * believable, non-graphic story so a demo can walk the whole survivor journey without typing.
 * Every name and number is fictional (555 numbers). Reset removes notes, contacts and the plan.
 */
enum class DemoPersona { CRISIS, PREPARING, AFTER }

data class DemoNote(val daysAgo: Int, val title: String, val body: String)
data class DemoContact(val name: String, val phone: String, val relationship: String, val sos: Boolean)
data class DemoScript(
    val notes: List<DemoNote>,
    val contacts: List<DemoContact>,
    val plan: SafetyPlanEntity,
    val planContacts: List<Pair<String, String>>,
    val cover: CoverVariant,
)

object DemoPersonas {
    private val sister = DemoContact("Priya (sister)", "+17805550142", "Sister", sos = true)
    private val friend = DemoContact("Jordan", "+17805550187", "Friend from work", sos = true)
    private val advocate = DemoContact("Dana (advocate)", "+17805550119", "Outreach worker", sos = false)

    fun script(persona: DemoPersona): DemoScript = when (persona) {
        DemoPersona.CRISIS -> DemoScript(
            notes = listOf(
                DemoNote(9, "Phone", "He went through my phone again and asked who Jordan is. I said a coworker."),
                DemoNote(4, "Car keys", "Keys were gone when I needed to pick up Maya. Found them in his jacket after."),
                DemoNote(0, "Tonight", "Yelling started around 8. I'm in the bathroom. Kids asleep. Priya knows the code word."),
            ),
            contacts = listOf(sister, friend),
            plan = SafetyPlanEntity(
                safePlace = "Priya's apartment (back door, she leaves the light on)",
                supportPeople = "Priya, Jordan",
                transport = "Taxi money in the coat lining; Priya can drive",
                dependents = "Maya (7), Leo (4)",
                checkedItems = setOf("phone", "keys", "children"),
                lastStep = 2,
            ),
            planContacts = listOf("Priya" to "+1 780 555 0142"),
            cover = CoverVariant.DEALS,
        )
        DemoPersona.PREPARING -> DemoScript(
            notes = listOf(
                DemoNote(41, "Bank card", "Card taken again. He says I can ask when I need money. Asked for \$40 for groceries, he said no."),
                DemoNote(33, "Work", "He called my manager pretending to be worried. Manager moved me off evening shifts."),
                DemoNote(26, "Phone check", "Made me unlock my phone at dinner. Read my messages out loud in front of the kids."),
                DemoNote(18, "Door", "Locked me out on the balcony for about 20 minutes. Neighbour in 4B saw."),
                DemoNote(11, "Talked to Dana", "Called the outreach line from the library. Dana explained protection orders and the Escaping Abuse Benefit."),
                DemoNote(5, "Documents", "Moved passports, birth certificates and Maya's health card to Priya's."),
                DemoNote(1, "Plan", "Lease ends in March. Dana can help with a Safer Spaces certificate. Bus pass is in my work locker."),
            ),
            contacts = listOf(sister, friend, advocate),
            plan = SafetyPlanEntity(
                safePlace = "Priya's apartment; shelter through ACWS if he finds it",
                supportPeople = "Priya, Jordan, Dana (outreach)",
                transport = "Bus pass in work locker; Priya drives on weekends",
                dependents = "Maya (7), Leo (4). School pickup list: only me and Priya",
                notes = "Leave on a weekday while he is at work. Kids picked up from school.",
                warningSigns = "He starts checking my phone and asking where I was",
                copingSteps = "Go to the kids' room, text Priya the code word",
                services = "ACWS 1-866-331-3933, Family Violence Info Line 310-1818",
                saferSteps = "New bank account at a different branch; documents at Priya's",
                reasons = "So Maya and Leo grow up feeling safe",
                checkedItems = setOf("identification", "health", "medication", "money", "documents", "children", "contacts"),
                lastStep = 5,
            ),
            planContacts = listOf("Priya" to "+1 780 555 0142", "Dana" to "+1 780 555 0119"),
            cover = CoverVariant.DEALS,
        )
        DemoPersona.AFTER -> DemoScript(
            notes = listOf(
                DemoNote(92, "Moved", "We left. Staying at the shelter. Kids are okay. Staff helped me apply for the Escaping Abuse Benefit."),
                DemoNote(80, "Protection order", "Emergency protection order granted. Court date for the longer order is set."),
                DemoNote(61, "New place", "Got keys to our own place. Maya picked her room."),
                DemoNote(30, "Work", "Back to full shifts. First paycheque into my own account."),
                DemoNote(7, "Good day", "Took the kids skating. Didn't check over my shoulder once."),
            ),
            contacts = listOf(sister, advocate),
            plan = SafetyPlanEntity(
                safePlace = "Home (new address shared only with Priya and the school)",
                supportPeople = "Priya, Dana, Thursday peer group",
                dependents = "Maya (8), Leo (5). School has a copy of the order",
                services = "Warriors Way Forward peer group, SACE counselling",
                reasons = "We're building a calm home",
                checkedItems = CHECKLIST_DONE,
                lastStep = 7,
                completed = true,
            ),
            planContacts = listOf("Priya" to "+1 780 555 0142"),
            cover = CoverVariant.COMPANION,
        )
    }

    private val CHECKLIST_DONE = PreparationRepository.CHECKLIST_IDS

    /** Rows for [NoteRepository.restoreMissing], so entries keep their original (backdated) times. */
    fun noteRows(notes: List<DemoNote>, nowMillis: Long): List<NoteEntity> {
        // Oldest first, chained from the genesis value exactly like NoteRepository.create (#93), so the
        // "Record intact" check passes for a demo story that starts on an empty journal (reset runs first).
        var previous = ca.weeklydeals.app.data.local.NoteHashChain.GENESIS_HASH
        return notes.sortedByDescending { it.daysAgo }.map {
            val at = nowMillis - it.daysAgo * DAY - (it.title.length % 7) * HOUR
            val iso = ca.weeklydeals.app.data.local.NoteHashChain.formatIso(at)
            val canonical = ca.weeklydeals.app.data.local.NoteHashChain.canonicalContent(NoteType.NOTE, it.title, it.body)
            val hash = ca.weeklydeals.app.data.local.NoteHashChain.computeHash(iso, previous, canonical)
            NoteEntity(
                id = UUID.randomUUID().toString(), type = NoteType.NOTE, title = it.title, body = it.body,
                createdAt = at, updatedAt = at, createdAtIso = iso, previousChainHash = previous,
                originalHash = hash, chainHash = hash, editedAtIso = null,
            ).also { previous = hash }
        }
    }

    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
}

/** Applies or clears a persona through the real repositories (so validation still runs). */
class DemoSeeder(
    private val notes: () -> NoteRepository?,
    private val contacts: () -> ContactRepository?,
    private val preparation: () -> PreparationRepository?,
    private val setCover: (CoverVariant) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun reset() {
        notes()?.let { repo -> repo.observeAll().first().forEach { repo.delete(it.id) } }
        contacts()?.let { repo -> repo.observeAll().first().forEach { repo.remove(it.id) } }
        preparation()?.let { repo ->
            repo.observePlanContacts().first().forEach { repo.removePlanContact(it.id) }
            repo.savePlan(SafetyPlanEntity())
        }
        setCover(CoverVariant.DEALS)
    }

    suspend fun apply(persona: DemoPersona) {
        reset()
        val script = DemoPersonas.script(persona)
        notes()?.restoreMissing(DemoPersonas.noteRows(script.notes, clock()))
        contacts()?.let { repo -> script.contacts.forEach { repo.add(it.name, it.phone, it.relationship, sosRecipient = it.sos) } }
        preparation()?.let { repo ->
            repo.savePlan(script.plan)
            script.planContacts.forEach { (name, phone) -> repo.addPlanContact(name, phone) }
        }
        setCover(script.cover)
    }
}
