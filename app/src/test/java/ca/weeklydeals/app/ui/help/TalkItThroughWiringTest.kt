package ca.weeklydeals.app.ui.help

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import ca.weeklydeals.app.data.supportchat.ChatTurn
import ca.weeklydeals.app.data.supportchat.SupportChatClient
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #135: the chat appears only with a backend client, and the screen sends turns through it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp-xhdpi")
class TalkItThroughWiringTest {
    @get:Rule val ui = createComposeRule()

    @Test fun talkEntryIsHiddenWithoutABackendClient() {
        ui.setContent { WeeklyDealsTheme { AssistantScreen(AssistantMode.Guide, gateway = null) } }
        ui.onAllNodesWithTag("talkEntry").assertCountEquals(0)
    }

    @Test fun talkEntryIsHiddenWhenSignedOut() {
        val client = SupportChatClient { "unused" }
        ui.setContent { WeeklyDealsTheme { AssistantScreen(AssistantMode.Guide, gateway = null, signedIn = false, talkClient = client) } }
        ui.onAllNodesWithTag("talkEntry").assertCountEquals(0)
    }

    @Test fun chatSendsTheConversationThroughTheBackendClient() {
        val sent = mutableListOf<List<ChatTurn>>()
        val client = SupportChatClient { history -> sent += history; "I hear you." }
        ui.setContent { WeeklyDealsTheme { AssistantScreen(AssistantMode.Guide, gateway = null, talkClient = client) } }
        ui.onNodeWithTag("talkEntry").performScrollTo().performClick()
        ui.onNodeWithTag("talkConsentAccept").performClick()
        ui.onNodeWithTag("talkInput").performTextInput("He checks my phone")
        ui.onNodeWithTag("talkSend").performClick()
        ui.waitForIdle()
        assertEquals(listOf(listOf(ChatTurn(fromUser = true, text = "He checks my phone"))), sent)
        ui.onNodeWithText("I hear you.").assertExists()
    }
}
