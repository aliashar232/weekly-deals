package ca.weeklydeals.app.ui.fakecall

import ca.weeklydeals.app.data.fakecall.FakeCallAlarms
import ca.weeklydeals.app.data.fakecall.FakeCallDelay
import ca.weeklydeals.app.data.fakecall.FakeCallScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeCallViewModelTest {
    private var exact = true
    private var fullScreen = true
    private var notifications = true
    private var now = 5_000L
    private val calls = mutableListOf<Pair<Long, String>>()
    private val alarms = object : FakeCallAlarms {
        override fun canScheduleExact() = exact
        override fun schedule(triggerAtMillis: Long, exact: Boolean, callerName: String) { calls += triggerAtMillis to callerName }
        override fun ringNow(callerName: String) { calls += 0L to callerName }
        override fun cancel() {}
    }

    private fun viewModel() = FakeCallViewModel(FakeCallScheduler(alarms) { now }, { fullScreen }, { notifications })

    @Test
    fun `scheduling shows the call time and cancelling clears it`() {
        val vm = viewModel()
        assertNull(vm.state.value.scheduledAtMillis)

        vm.schedule("  Mom ", FakeCallDelay.IN_ONE_MINUTE)
        assertEquals(65_000L, vm.state.value.scheduledAtMillis)
        assertEquals(listOf(65_000L to "Mom"), calls)

        vm.cancel()
        assertNull(vm.state.value.scheduledAtMillis)
    }

    @Test
    fun `a blank name schedules nothing`() {
        val vm = viewModel()

        vm.schedule("   ", FakeCallDelay.IN_ONE_MINUTE)

        assertTrue(calls.isEmpty())
        assertNull(vm.state.value.scheduledAtMillis)
    }

    @Test
    fun `refresh picks up permission changes made in system settings`() {
        exact = false
        fullScreen = false
        notifications = false
        val vm = viewModel()
        assertFalse(vm.state.value.canScheduleExact)
        assertFalse(vm.state.value.canUseFullScreenIntent)
        assertFalse(vm.state.value.notificationsEnabled)

        exact = true
        fullScreen = true
        notifications = true
        vm.refresh()

        assertTrue(vm.state.value.canScheduleExact)
        assertTrue(vm.state.value.canUseFullScreenIntent)
        assertTrue(vm.state.value.notificationsEnabled)
    }

    @Test
    fun `refresh drops a call that has already rung`() {
        val vm = viewModel()
        vm.schedule("Sam", FakeCallDelay.IN_ONE_MINUTE)

        now = 65_000L
        vm.refresh()

        assertNull(vm.state.value.scheduledAtMillis)
    }
}
