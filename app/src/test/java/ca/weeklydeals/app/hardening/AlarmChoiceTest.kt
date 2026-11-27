package ca.weeklydeals.app.hardening

import ca.weeklydeals.app.data.checkin.AlarmChoice
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmChoiceTest {
    @Test fun exactWhenPermitted() = assertEquals(AlarmChoice.Method.EXACT_IDLE, AlarmChoice.pick(true))
    @Test fun inexactWhenNotPermitted() = assertEquals(AlarmChoice.Method.INEXACT_IDLE, AlarmChoice.pick(false))
}
