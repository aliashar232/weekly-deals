package ca.weeklydeals.app.ui.text

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.location.LOCATION_RATIONALE_TEXT
import ca.weeklydeals.app.ui.location.LOCATION_RATIONALE_TITLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiTextTest {
    @Test fun nestedResourceArgumentsResolveBeforeFormatting() {
        val text = UiText.Resource(R.string.hidden_share_field, listOf(
            UiText.Resource(R.string.hidden_situation_summary_be35),
        ))
        assertEquals("Share Situation summary", text.asString(RuntimeEnvironment.getApplication()))
    }

    @Test fun userSuppliedTextIsNotInterpretedAsAFormatString() {
        assertEquals("100% ready %s", UiText.Dynamic("100% ready %s").asString(RuntimeEnvironment.getApplication()))
    }

    @Test fun locationPermissionRationaleKeepsTheCoverWording() {
        val context = RuntimeEnvironment.getApplication()
        val text = (LOCATION_RATIONALE_TITLE.asString(context) + " " + LOCATION_RATIONALE_TEXT.asString(context)).lowercase()
        assertTrue(text.contains("deals"))
        for (word in listOf("safe", "abuse", "track", "share", "contact", "emergency", "trusted")) {
            assertFalse("rationale mentions '$word'", text.contains(word))
        }
    }
}
