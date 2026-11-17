package ca.weeklydeals.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.fakecall.FakeCallDelay
import ca.weeklydeals.app.ui.fakecall.FakeCallScreen
import ca.weeklydeals.app.ui.fakecall.FakeCallUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Story 63.1: the hidden-app screen that schedules the fake call. */
@RunWith(AndroidJUnit4::class)
class FakeCallScreenTest {
    @get:Rule val ui = createComposeRule()

    private var state by mutableStateOf(FakeCallUiState())
    private val scheduled = mutableListOf<Pair<String, FakeCallDelay>>()
    private var cancelled = false
    private var exactSettingsOpened = false
    private var fullScreenSettingsOpened = false

    private fun show() = ui.setContent {
        WeeklyDealsTheme {
            FakeCallScreen(
                state = state,
                onBack = {},
                onSchedule = { name, delay -> scheduled += name to delay },
                onCancel = { cancelled = true },
                onOpenExactAlarmSettings = { exactSettingsOpened = true },
                onOpenFullScreenSettings = { fullScreenSettingsOpened = true },
                onOpenNotificationSettings = {},
            )
        }
    }

    @Test fun schedulesAPresetCallerInFiveMinutes() {
        show()
        ui.onNodeWithTag("fakeCallPreset-WORK").performScrollTo().performClick()
        ui.onNodeWithTag("fakeCallWhen-IN_FIVE_MINUTES").performScrollTo().performClick()
        ui.onNodeWithTag("fakeCallSchedule").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf("Work" to FakeCallDelay.IN_FIVE_MINUTES), scheduled) }
    }

    @Test fun customNameIsRequiredAndThenUsed() {
        show()
        ui.onNodeWithTag("fakeCallPreset-CUSTOM").performScrollTo().performClick()
        ui.onNodeWithTag("fakeCallSchedule").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithTag("fakeCallCustomName").performTextInput("Dr. Lee")
        ui.onNodeWithTag("fakeCallWhen-NOW").performScrollTo().performClick()
        ui.onNodeWithTag("fakeCallSchedule").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf("Dr. Lee" to FakeCallDelay.NOW), scheduled) }
    }

    @Test fun scheduledCallShowsItsTimeAndCanBeCancelled() {
        state = FakeCallUiState(scheduledAtMillis = System.currentTimeMillis() + 60_000L)
        show()
        ui.onNodeWithTag("fakeCallScheduled").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Cancel scheduled call").performScrollTo().performClick()
        ui.runOnIdle { assertTrue(cancelled) }
    }

    @Test fun noScheduledCallMeansNoCancelButton() {
        show()
        ui.onNodeWithTag("fakeCallCancel").assertDoesNotExist()
    }

    @Test fun inexactAlarmsExplainTheDelayAndOpenAlarmSettings() {
        state = FakeCallUiState(canScheduleExact = false)
        show()
        ui.onNode(hasText("may come a little late", substring = true)).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Open Alarms & reminders settings").performScrollTo().performClick()
        ui.runOnIdle { assertTrue(exactSettingsOpened) }
    }

    @Test fun fullScreenOffExplainsAndOpensItsSetting() {
        state = FakeCallUiState(canUseFullScreenIntent = false)
        show()
        ui.onNodeWithTag("fakeCallFullScreenNotice").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Allow full-screen calls").performScrollTo().performClick()
        ui.runOnIdle { assertTrue(fullScreenSettingsOpened) }
    }

    @Test fun noNoticesWhenEverythingIsAllowed() {
        show()
        ui.onNodeWithTag("fakeCallExactNotice").assertDoesNotExist()
        ui.onNodeWithTag("fakeCallFullScreenNotice").assertDoesNotExist()
    }
}

