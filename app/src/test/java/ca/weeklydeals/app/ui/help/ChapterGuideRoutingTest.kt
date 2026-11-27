package ca.weeklydeals.app.ui.help

import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterModule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterGuideRoutingTest {
    private val guide = LocalAppGuide()

    @Test
    fun routesMoneyToLeaveToMoneyBenefitsModule() = runBlocking {
        val answer = guide.answer("I need money to leave and pay a damage deposit", null)
        assertEquals(R.string.chapter_guide_reply_money, answer.textRes)
        assertEquals(ChapterModule.MoneyBenefits, answer.chapterModule)
    }

    @Test
    fun routesLeaseAndHousingQueriesToHousingMovingModule() = runBlocking {
        val lease = guide.answer("How do I break my lease early?", null)
        assertEquals(R.string.chapter_guide_reply_housing, lease.textRes)
        assertEquals(ChapterModule.HousingMoving, lease.chapterModule)

        val stay = guide.answer("Where can I stay in Edmonton?", null)
        assertEquals(R.string.chapter_guide_reply_housing, stay.textRes)
        assertEquals(ChapterModule.HousingMoving, stay.chapterModule)
    }

    @Test
    fun routesProtectionOrderAndCourtToLegalCourtModule() = runBlocking {
        val epo = guide.answer("How do I get a protection order?", null)
        assertEquals(R.string.chapter_guide_reply_legal, epo.textRes)
        assertEquals(ChapterModule.LegalCourt, epo.chapterModule)

        val court = guide.answer("I have a court date next week", null)
        assertEquals(R.string.chapter_guide_reply_legal, court.textRes)
        assertEquals(ChapterModule.LegalCourt, court.chapterModule)
    }

    @Test
    fun routesAloneAndNewPhoneToFreshStartModule() = runBlocking {
        val alone = guide.answer("I feel alone after leaving", null)
        assertEquals(R.string.chapter_guide_reply_fresh, alone.textRes)
        assertEquals(ChapterModule.FreshStart, alone.chapterModule)

        val phone = guide.answer("Should I get a new phone and SIM?", null)
        assertEquals(R.string.chapter_guide_reply_fresh, phone.textRes)
        assertEquals(ChapterModule.FreshStart, phone.chapterModule)
    }

    @Test
    fun routesChildrenAndPetsQueriesToChildrenPetsModule() = runBlocking {
        val children = guide.answer("How do I update my child's school pickup list?", null)
        assertEquals(R.string.chapter_guide_reply_children_pets, children.textRes)
        assertEquals(ChapterModule.ChildrenPets, children.chapterModule)

        val pets = guide.answer("I am worried about leaving my dog behind", null)
        assertEquals(R.string.chapter_guide_reply_children_pets, pets.textRes)
        assertEquals(ChapterModule.ChildrenPets, pets.chapterModule)
    }

    @Test
    fun routesChapterTopicsDirectly() = runBlocking {
        assertEquals(ChapterModule.MoneyBenefits, guide.answer("", HelpTopic.CHAPTER_MONEY).chapterModule)
        assertEquals(ChapterModule.HousingMoving, guide.answer("", HelpTopic.CHAPTER_HOUSING).chapterModule)
        assertEquals(ChapterModule.LegalCourt, guide.answer("", HelpTopic.CHAPTER_LEGAL).chapterModule)
        assertEquals(ChapterModule.FreshStart, guide.answer("", HelpTopic.CHAPTER_FRESH).chapterModule)
        assertEquals(ChapterModule.ChildrenPets, guide.answer("", HelpTopic.CHAPTER_CHILDREN_PETS).chapterModule)
    }

    @Test
    fun preservesExistingAppHelpRoutingWithoutChapterModule() = runBlocking {
        val wallet = guide.answer("How does the wallet work?", null)
        assertEquals(R.string.help_reply_wallet, wallet.textRes)
        assertNull(wallet.chapterModule)

        val safetyPlan = guide.answer("Where is my safety plan?", null)
        assertEquals(R.string.help_reply_safety_plan, safetyPlan.textRes)
        assertNull(safetyPlan.chapterModule)
    }
}
