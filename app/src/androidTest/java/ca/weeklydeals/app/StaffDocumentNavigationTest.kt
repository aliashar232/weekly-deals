package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthRepository
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StaffDocumentNavigationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun staffRetainTheirInboxAndCanOpenSharedDocumentsWithoutASurvivorVault() {
        val repository = object : AuthRepository by UnavailableAuthRepository {
            override val authState = MutableStateFlow<AuthState>(AuthState.SignedIn("test-staff", Role.ADMIN))
            override suspend fun currentRole() = Role.ADMIN
        }
        val auth = AuthViewModel(AuthManager(repository))
        // No document repository and no sharing backend: staff never have a survivor vault.
        ui.setContent {
            WeeklyDealsTheme {
                WeeklyDealsApp(
                    authViewModel = auth,
                    getDocumentRepository = { null },
                    getDocumentSharing = { null },
                    getCurrentRole = { Role.ADMIN },
                )
            }
        }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("staffDocuments").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Support inbox").assertIsDisplayed()

        ui.onNodeWithTag("staffDocuments").performClick()
        ui.onNodeWithText("Documents explicitly shared with you").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Document sharing is unavailable.").assertExists()
        ui.onNodeWithTag("pickDocument").assertDoesNotExist()

        ui.onNodeWithTag("staffDocuments").performClick()
        ui.onNodeWithText("Shared documents").assertIsDisplayed()
        ui.onNodeWithText("Support inbox").assertIsDisplayed()
        ui.onNodeWithText("Documents explicitly shared with you").assertDoesNotExist()
    }
}
