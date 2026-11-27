package ca.weeklydeals.app.ui.resources

import org.junit.Assert.assertEquals
import org.junit.Test

class SignalForHelpTest {
    @Test fun there_are_three_distinct_steps() {
        assertEquals(3, SignalForHelp.stepCaptions.size)
        assertEquals(3, SignalForHelp.stepCaptions.toSet().size)
    }
}
