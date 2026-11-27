package ca.weeklydeals.app.ui.preparation

import ca.weeklydeals.app.data.local.entity.SafetyPlanContactEntity
import ca.weeklydeals.app.data.local.entity.SafetyPlanEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandoffCardTest {

    private val labels = HandoffCardLabels(
        header = "ADVOCATE HANDOFF CARD",
        name = "First name or nickname",
        safeContact = "Safest way to contact me",
        safeTimesPrefix = "Safe times",
        needs = "What I need",
        languages = "Languages",
        accessibility = "Accessibility needs",
        note = "One line for the advocate",
        needNames = mapOf(
            HandoffNeed.SHELTER to "Shelter",
            HandoffNeed.PROTECTION_ORDER to "Protection order",
            HandoffNeed.MONEY to "Money",
            HandoffNeed.HOUSING to "Housing",
            HandoffNeed.COUNSELLING to "Counselling",
            HandoffNeed.CHILDREN to "Children",
            HandoffNeed.PETS to "Pets",
        ),
    )

    @Test
    fun `prefillFromPlan maps contact, inferred needs, and first note line`() {
        val plan = SafetyPlanEntity(
            safePlace = "Local emergency shelter",
            dependents = "Two kids and one small dog",
            notes = "Prefer text before calling\nSecond line not included",
            checkedItems = setOf("money", "children"),
        )
        val contacts = listOf(
            SafetyPlanContactEntity(id = "c1", name = "Maya", phone = "780-555-0101", position = 0),
        )

        val prefill = HandoffCardFormatter.prefillFromPlan(plan, contacts)

        assertEquals("Maya: 780-555-0101", prefill.safeContact)
        assertEquals(
            setOf(HandoffNeed.MONEY, HandoffNeed.CHILDREN, HandoffNeed.PETS, HandoffNeed.SHELTER),
            prefill.needs,
        )
        assertEquals("Prefer text before calling", prefill.note)
        assertFalse(prefill.isEmpty)
    }

    @Test
    fun `prefillFromPlan falls back to supportPeople and dependents when contacts and notes are blank`() {
        val plan = SafetyPlanEntity(
            supportPeople = "Work phone 780-555-0199\nBackup line",
            dependents = "Cat needs carrier",
        )

        val prefill = HandoffCardFormatter.prefillFromPlan(plan, emptyList())

        assertEquals("Work phone 780-555-0199", prefill.safeContact)
        assertEquals(setOf(HandoffNeed.PETS), prefill.needs)
        assertEquals("Cat needs carrier", prefill.note)
    }

    @Test
    fun `lines combines safe contact with safe times and omits blank fields`() {
        val data = HandoffCardData(
            name = "Sam",
            safeContact = "Text 780-555-0142",
            safeTimes = "Weekdays 9am-2pm",
            needs = setOf(HandoffNeed.HOUSING, HandoffNeed.SHELTER),
            languages = "English, Spanish",
        )

        val result = HandoffCardFormatter.lines(data, labels)

        assertEquals(4, result.size)
        assertEquals(HandoffCardLine("First name or nickname", "Sam"), result[0])
        assertEquals(
            HandoffCardLine("Safest way to contact me", "Text 780-555-0142 (Safe times: Weekdays 9am-2pm)"),
            result[1],
        )
        // Enum declaration order is preserved: Shelter before Housing.
        assertEquals(HandoffCardLine("What I need", "Shelter, Housing"), result[2])
        assertEquals(HandoffCardLine("Languages", "English, Spanish"), result[3])
    }

    @Test
    fun `toQrPayload returns empty string for blank card`() {
        val empty = HandoffCardData(name = "   ", safeContact = "")
        assertTrue(empty.isEmpty)
        assertEquals("", HandoffCardFormatter.toQrPayload(empty, labels))
    }

    @Test
    fun `toQrPayload formats card text and truncates safely at maxLength`() {
        val data = HandoffCardData(
            name = "Sam",
            note = "A".repeat(400),
        )

        val payload = HandoffCardFormatter.toQrPayload(data, labels, maxLength = 120)

        assertTrue(payload.startsWith("ADVOCATE HANDOFF CARD\nFirst name or nickname: Sam\n"))
        assertEquals(120, payload.length)
        assertTrue(payload.endsWith("..."))
    }
}
