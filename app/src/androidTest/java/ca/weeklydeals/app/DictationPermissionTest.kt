package ca.weeklydeals.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.ui.components.DictationViewModel
import ca.weeklydeals.app.ui.components.LocalDictation
import ca.weeklydeals.app.ui.dashboard.ChatScreen
import ca.weeklydeals.app.ui.dashboard.ChatUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Demo test for 49.2. In its own class because it needs the microphone not yet granted, and
 * revoking a permission from a test kills the app: DictationTest grants it, and this sorts first.
 */
@RunWith(AndroidJUnit4::class)
class DictationPermissionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun firstUseExplainsTheMicrophoneBeforeAskingAndNotNowKeepsItOff() {
        val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        assumeFalse("The microphone is already allowed on this device", granted)
        val speech = ScriptedDictation()
        val model = DictationViewModel(speech)
        ui.setContent {
            WeeklyDealsTheme {
                CompositionLocalProvider(LocalDictation provides model) {
                    ChatScreen(ChatUiState(canSend = true), onSendMessage = {})
                }
            }
        }
        ui.onNodeWithTag("dictate_chat_null").performClick()
        ui.onNodeWithText(context.getString(R.string.dictation_permission_title)).assertIsDisplayed()
        ui.onNodeWithTag("dictationNotNow").performClick()
        ui.waitForIdle()
        assertFalse("The microphone must stay off until it is allowed", speech.running)
    }
}
