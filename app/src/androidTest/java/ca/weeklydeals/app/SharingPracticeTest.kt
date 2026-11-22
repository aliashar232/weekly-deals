package ca.weeklydeals.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.ui.entries.SharingPractice
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharingPracticeTest {
    @get:Rule val ui = createComposeRule()

    @Test fun rehearsalShowsOnlyChosenSentenceThenRestoresTheOwnersOriginal() {
        ui.setContent { WeeklyDealsTheme { SharingPractice({}, {}) } }
        ui.onNodeWithTag("practicePreview").assertIsNotEnabled()
        ui.onNodeWithText("Please call me at six!").performScrollTo().performClick()
        ui.onNodeWithTag("practicePreview").performScrollTo().performClick()
        ui.onNodeWithText("Please call me at six!").assertExists()
        ui.onNodeWithText("My notebook is at home.", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Share with practice contact").performScrollTo().performClick()
        ui.onNodeWithText("Remove access").performScrollTo().performClick()
        ui.onNodeWithTag("practiceRemoved").assertExists()
        ui.onNodeWithText("My notebook is at home.", substring = true).assertExists()
    }

    @Test fun quickExitWorksBeforeSelectingText() {
        var exited = false
        ui.setContent { WeeklyDealsTheme { SharingPractice({}, { exited = true }) } }
        ui.onNodeWithTag("quickExitButton").performClick()
        ui.runOnIdle { assertTrue(exited) }
    }
}
