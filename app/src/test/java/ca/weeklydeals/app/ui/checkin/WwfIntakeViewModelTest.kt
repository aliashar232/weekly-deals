package ca.weeklydeals.app.ui.checkin

import ca.weeklydeals.app.data.checkin.*
import ca.weeklydeals.app.ui.help.WwfDangerCues
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class WwfIntakeViewModelTest {
    @Test fun firstThreeYesImmediatelyOfferHelpAndSkipAdvances() {
        val vm = WwfIntakeViewModel()
        for (n in 1..3) {
            vm.answer(Answer.YES)
            assertEquals(IntakeStep.Crisis, vm.step)
            assertEquals(n, vm.question)
            vm.advance()
        }
        vm.answer(Answer.SKIP)
        assertEquals(Answer.SKIP, vm.answers[4])
        assertEquals(5, vm.question)
    }

    @Test fun failureRetainsOnlyTheOpenDraftAndAcknowledgmentClearsIt() = runTest {
        val vm = WwfIntakeViewModel()
        repeat(10) { vm.answer(Answer.SKIP) }
        vm.contact = SafeContact(SafeContact.Mode.CODE_WORD, codeWord = "fictional")
        vm.step = IntakeStep.Review
        val repo = FakeIntakeRepository()
        val offline = object : IntakeRepository by repo {
            override suspend fun submit(answers: Map<Int,Answer>,ruleResult:RuleResult,safeContact:SafeContact):Intake =
                throw java.io.IOException("offline")
        }
        vm.submit(offline,null) { _,_ -> fail() }
        assertTrue(vm.failed)
        assertEquals(10,vm.answers.size)
        assertTrue(WwfIntakeViewModel().answers.isEmpty())
        vm.submit(repo,null) { id,_ -> assertTrue(id.isNotBlank()) }
        assertTrue(vm.answers.isEmpty())
        assertNull(vm.contact.codeWord)
        assertEquals(IntakeStep.Sent,vm.step)
    }

    @Test fun localCuesRespectWordsAndIgnoreCase() {
        for(s in listOf("he has a gun","HURT ME","someone is tracking me","strangled","overdose")) assertTrue(s,WwfDangerCues.matches(s))
        for(s in listOf("begun","skill building","my keyboard")) assertFalse(s,WwfDangerCues.matches(s))
    }
}
