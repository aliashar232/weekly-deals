package ca.weeklydeals.app.core

import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.PreparationRepository
import ca.weeklydeals.app.data.weather.CoverVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Story #104: every demo story passes the same validation real input does, and stays fictional. */
class DemoPersonasTest {
    private val all = DemoPersona.entries.map(DemoPersonas::script)

    @Test fun contactPhonesAreValidAndFictional() {
        all.flatMap { it.contacts }.forEach {
            assertTrue(it.phone, ContactRepository.validPhone(it.phone))
            assertTrue("use 555 numbers: ${it.phone}", it.phone.contains("555"))
        }
    }

    @Test fun planChecklistUsesKnownItems() {
        all.forEach { assertTrue(PreparationRepository.CHECKLIST_IDS.containsAll(it.plan.checkedItems)) }
    }

    @Test fun planFieldsFitTheLimit() {
        all.forEach { s ->
            listOf(s.plan.safePlace, s.plan.supportPeople, s.plan.transport, s.plan.dependents, s.plan.notes,
                s.plan.warningSigns, s.plan.copingSteps, s.plan.services, s.plan.saferSteps, s.plan.reasons)
                .forEach { assertTrue(it.length <= 1000) }
        }
    }

    @Test fun notesAreBackdatedInOrder() {
        val now = 1_800_000_000_000L
        val rows = DemoPersonas.noteRows(DemoPersonas.script(DemoPersona.PREPARING).notes, now)
        assertEquals(7, rows.size)
        assertTrue(rows.zipWithNext().all { (a, b) -> a.createdAt < b.createdAt })
        assertTrue(rows.all { it.createdAt <= now && !it.shared })
    }

    @Test fun onlyTheAfterStoryDropsTheDisguise() {
        assertEquals(CoverVariant.DEALS, DemoPersonas.script(DemoPersona.CRISIS).cover)
        assertEquals(CoverVariant.DEALS, DemoPersonas.script(DemoPersona.PREPARING).cover)
        assertEquals(CoverVariant.COMPANION, DemoPersonas.script(DemoPersona.AFTER).cover)
    }

    @Test fun demoNotesPassTheTamperCheck() {
        DemoPersona.entries.forEach { persona ->
            val rows = DemoPersonas.noteRows(DemoPersonas.script(persona).notes, 1_800_000_000_000L)
            assertTrue(persona.name, ca.weeklydeals.app.data.local.NoteHashChain.verifyChain(rows) is ca.weeklydeals.app.data.local.ChainVerification.Intact)
        }
    }
}
