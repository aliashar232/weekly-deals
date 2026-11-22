package ca.weeklydeals.app.admin

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.WeeklyDealsApp
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.AuthRepository
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.ui.auth.AuthViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every way out of the admin dashboard must end the admin session (backlog 35.5): an admin
 * account must never stay signed in on a phone that looks like a deals app.
 */
@RunWith(AndroidJUnit4::class)
class AdminSessionExitTest {
    @get:Rule val ui = createComposeRule()

    private class AdminAuthRepository : AuthRepository {
        var signOuts = 0
        val state = MutableStateFlow<AuthState>(AuthState.SignedOut)

        override suspend fun signUp(email: String, password: String, role: Role, inviteCode: String?): AuthResult<Role> =
            AuthResult.Success(role)

        override suspend fun signIn(email: String, password: String): AuthResult<Role> {
            state.value = AuthState.SignedIn("admin-uid", Role.ADMIN)
            return AuthResult.Success(Role.ADMIN)
        }

        override suspend fun sendPasswordReset(email: String): AuthResult<Unit> = AuthResult.Success(Unit)

        override fun signOut() {
            signOuts++
            state.value = AuthState.SignedOut
        }

        override suspend fun currentRole(): Role? = (state.value as? AuthState.SignedIn)?.role

        override val authState = state
    }

    private val repository = AdminAuthRepository()
    private var backgroundExit: (() -> Unit)? = null

    @Before
    fun signInAsAdmin() {
        val viewModel = AuthViewModel(AuthManager(repository))
        ui.setContent {
            WeeklyDealsApp(
                authViewModel = viewModel,
                registerBackgroundExit = { backgroundExit = it },
                adminContent = { _, _, _ -> Text("ADMIN AREA") },
            )
        }
        ui.onNodeWithText("Login / Sign up").performClick()
        ui.onNodeWithText("Sign in").performScrollTo().performClick()
        ui.onNodeWithTag("Email address").performTextInput("admin@example.test")
        ui.onNodeWithTag("Password").performTextInput("demo-password-123")
        ui.onNodeWithTag("authSubmit").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("ADMIN AREA").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun backFromTheAdminAreaSignsOut() {
        Espresso.pressBack()
        ui.waitForIdle()

        assertEquals(1, repository.signOuts)
        ui.onNodeWithText("ADMIN AREA").assertDoesNotExist()
    }

    @Test
    fun backgroundingFromTheAdminAreaSignsOut() {
        val exit = backgroundExit
        assertNotNull(exit)
        ui.runOnIdle { exit!!.invoke() }
        ui.waitForIdle()

        assertEquals(1, repository.signOuts)
        ui.onNodeWithText("ADMIN AREA").assertDoesNotExist()
    }
}
