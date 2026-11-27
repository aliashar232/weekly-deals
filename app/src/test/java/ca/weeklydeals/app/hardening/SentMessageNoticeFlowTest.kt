package ca.weeklydeals.app.hardening

import ca.weeklydeals.app.ui.callout.SentMessageNoticeFlow
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SentMessageNoticeFlowTest {
    @Test fun nothingOpensUntilContinue() {
        val flow = SentMessageNoticeFlow()
        var opened = 0
        flow.request { opened++ }
        assertTrue(flow.isShowing)
        assertEquals(0, opened)
        assertTrue(flow.confirm())
        assertEquals(1, opened)
        assertFalse(flow.isShowing)
    }

    @Test fun cancelNeverOpens() {
        val flow = SentMessageNoticeFlow()
        var opened = 0
        flow.request { opened++ }
        flow.cancel()
        assertFalse(flow.confirm())
        assertEquals(0, opened)
    }

    @Test fun continueOnlyWorksOnce() {
        val flow = SentMessageNoticeFlow()
        var opened = 0
        flow.request { opened++ }
        flow.confirm(); flow.confirm()
        assertEquals(1, opened)
    }

    @Test fun noticeTextIsTheAgreedLine() {
        val dir = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        val en = File(dir, "values/strings_hardening.xml").readText()
        assertTrue(en.contains("Texts you send stay in your Sent messages. Delete this one afterwards, or tell them in person."))
        assertTrue(File(dir, "values-es/strings_hardening.xml").readText().contains("hardening_sent_notice"))
    }
}
