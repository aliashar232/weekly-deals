package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import ca.weeklydeals.app.ui.dashboard.TrustedContactUiModel
import ca.weeklydeals.app.ui.dashboard.ChatThreadUiModel
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.ui.dashboard.ChatScreen
import ca.weeklydeals.app.ui.dashboard.ChatUiState
import ca.weeklydeals.app.ui.dashboard.ChatExpiryOption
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
                ChatScreen(state = ChatUiState(canSend = true), onSendMessage = sent::add)
            }
        }

        compose.onNodeWithTag("chatMessageInput").performTextInput("  Are you safe?  ")
        compose.onNodeWithTag("chatSendButton").assertIsEnabled().performClick()

        compose.runOnIdle { assertEquals(listOf("Are you safe?"), sent) }
    }

    @Test fun unpairedContactsExplainPairingAndCannotSend() {
        var opened = false
        var refreshed = 0
        compose.setContent {
            WeeklyDealsTheme { ChatScreen(ChatUiState(unpairedContacts = listOf(
                TrustedContactUiModel("local", "Morgan", "+17805551234", "Friend"))), {},
                onRefreshPairings = { refreshed++ }, onOpenContacts = { opened = true }) }
        }
        compose.onNodeWithTag("unpairedMessageContacts").assertTextContains("Morgan", substring = true)
        compose.onNodeWithTag("chatMessageInput").performTextInput("Cannot send yet")
        compose.onNodeWithTag("chatSendButton").assertIsNotEnabled()
        compose.onNodeWithTag("messageContacts").performClick()
        compose.runOnIdle { assertEquals(true, opened); assertEquals(1, refreshed) }
    }

    @Test fun selectingAContactClearsThePreviousRecipientsDraft() {
        var state by mutableStateOf(ChatUiState(canSend = true, selectedThreadId = "one",
            threads = listOf(ChatThreadUiModel("one", "Morgan"), ChatThreadUiModel("two", "Alex"))))
        compose.setContent {
            WeeklyDealsTheme { ChatScreen(state, {}, onSelectThread = { state = state.copy(selectedThreadId = it) }) }
        }
        compose.onNodeWithTag("chatMessageInput").performTextInput("For Morgan only")
        compose.onNodeWithTag("chatThread_two").performClick()
        compose.onNodeWithTag("chatMessageInput").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        compose.onNodeWithTag("chatSendButton").assertIsNotEnabled()
    }

    @Test fun expirySelectionIsPassedBackAndKeptWhileComposing() {
        var state by mutableStateOf(ChatUiState(canSend = true))
        var sentWithExpiry: ChatExpiryOption? = null
        compose.setContent {
            WeeklyDealsTheme {
                ChatScreen(
                    state,
                    onSendMessage = { sentWithExpiry = state.selectedExpiry },
                    onSelectExpiry = { state = state.copy(selectedExpiry = it) },
                )
            }
        }
        compose.onNodeWithTag("chatExpiry_ONE_HOUR").performClick()
        compose.onNodeWithTag("chatExpiry_ONE_HOUR").assertIsSelected()
        compose.onNodeWithTag("chatMessageInput").performTextInput("Remove this later")
        compose.onNodeWithTag("chatSendButton").performClick()
        compose.runOnIdle { assertEquals(ChatExpiryOption.ONE_HOUR, sentWithExpiry) }
    }
}
