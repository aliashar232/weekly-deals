package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.ui.dashboard.ChatScreen
import ca.weeklydeals.app.ui.dashboard.ChatUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun sendButtonPassesTrimmedMessageToHandler() {
        val sent = mutableListOf<String>()
        compose.setContent {
            WeeklyDealsTheme {
                ChatScreen(state = ChatUiState(), onSendMessage = sent::add)
            }
        }

        compose.onNodeWithTag("chatMessageInput").performTextInput("  Are you safe?  ")
        compose.onNodeWithTag("chatSendButton").assertIsEnabled().performClick()

        compose.runOnIdle { assertEquals(listOf("Are you safe?"), sent) }
    }
}
