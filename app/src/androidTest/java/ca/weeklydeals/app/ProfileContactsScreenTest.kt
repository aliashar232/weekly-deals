package ca.weeklydeals.app

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import ca.weeklydeals.app.data.local.entity.SafeToStay
import ca.weeklydeals.app.data.remote.SharedProfile
import ca.weeklydeals.app.ui.dashboard.*
import ca.weeklydeals.app.ui.profile.*
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileContactsScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun dashboardOpensProfileAndSupportsQuickExit() {
        var exited = false
        ui.setContent {
            WeeklyDealsTheme { DashboardScreen(onQuickExit = { exited = true },
                profileState = ProfileUiState(role = Role.SURVIVOR, loading = false)) }
        }
        ui.onNodeWithTag("dashboardTabPeople").performClick()
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Your information"))
        ui.onNodeWithText("Your information").performClick()
        ui.onNodeWithTag("profile-situationSummary").assertIsDisplayed()
        ui.onNodeWithText("Quick Exit").performClick()
        ui.runOnIdle { assertTrue(exited) }
    }

    @Test fun ownerChoosesIndividualFieldsAndTrustedViewShowsOnlySharedValues() {
        var saved: ProfileEntity? = null
        var trusted by mutableStateOf(false)
        ui.setContent {
            WeeklyDealsTheme {
                ProfileScreen(if (trusted) ProfileUiState(role = Role.TRUSTED, loading = false,
                    shared = listOf(SharedProfile("paired-owner", mapOf("situationSummary" to "SHARED"))))
                else ProfileUiState(role = Role.SURVIVOR, loading = false),
                    onSave = { saved = it }, onReload = {}, onRetryPublish = {})
            }
        }
        ui.onNodeWithTag("share-situationSummary").assertIsOff()
        ui.onNodeWithTag("profile-situationSummary").performTextInput("SHARED")
        ui.onNodeWithTag("profile-medicalInfo").performScrollTo().performTextInput("PRIVATE")
        ui.onNodeWithTag("share-situationSummary").performScrollTo().performClick()
        ui.onNodeWithTag("saveProfile").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(setOf("situationSummary"), saved!!.sharedFields)
            assertEquals("PRIVATE", saved!!.medicalInfo)
            trusted = true
        }
        ui.onNodeWithText("SHARED").assertIsDisplayed()
        ui.onNodeWithText("PRIVATE").assertDoesNotExist()
        ui.onNodeWithText("Medical information").assertDoesNotExist()
    }

    @Test fun editPrefillsValidatesAndDeleteRequiresConfirmation() {
        val original = TrustedContactUiModel("contact", "Morgan", "+15555550123", "Friend", "morgan@example.test",
            sosRecipient = true, safeToStay = SafeToStay.YES)
        var state by mutableStateOf(TrustedContactsUiState(contacts = listOf(original)))
        var removed = false
        ui.setContent {
            WeeklyDealsTheme {
                TrustedContactsScreen(state, false, {}, onSaveContact = { id, draft ->
                    assertEquals(original.id, id)
                    state = state.copy(contacts = listOf(original.copy(name = draft.name, phoneE164 = draft.phoneE164,
                        email = draft.email)), saveRevision = state.saveRevision + 1)
                }, onRemoveContact = { removed = true; state = state.copy(contacts = emptyList()) },
                    onSetSosRecipient = { _, _ -> }, onInviteContact = {})
            }
        }
        ui.onNodeWithText("Safe to stay").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("editTrustedContact_contact").performScrollTo().performClick()
        ui.onNodeWithTag("trustedContactName").assertTextContains("Morgan").performTextReplacement("Updated")
        ui.onNodeWithTag("trustedContactPhone").assertTextContains(original.phoneE164)
        ui.onNodeWithTag("trustedContactPhone").performTextReplacement("invalid")
        ui.onNodeWithTag("saveTrustedContact").performClick()
        ui.onNodeWithText("Edit trusted contact").assertIsDisplayed()
        ui.onNodeWithTag("trustedContactPhone").performTextReplacement("(780) 555-1234")
        ui.onNodeWithTag("saveTrustedContact").performClick()
        ui.onNodeWithText("Updated").assertIsDisplayed()
        ui.onNodeWithTag("removeTrustedContact_contact").performScrollTo().performClick()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle { assertFalse(removed) }
        ui.onNodeWithTag("removeTrustedContact_contact").performScrollTo().performClick()
        ui.onNodeWithTag("confirmRemoveTrustedContact").performClick()
        ui.runOnIdle { assertTrue(removed) }
        ui.onNodeWithTag("trustedContact_contact").assertDoesNotExist()
    }
}
