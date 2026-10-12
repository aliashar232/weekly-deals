package ca.weeklydeals.app.data.notifications

import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.Role
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PushRegistrationTest {

    private class FakeTokens : PushTokenRepository {
        var token = "token-1"
        val calls = mutableListOf<String>()
        var failSave = false

        override suspend fun currentToken(): String = token

        override suspend fun save(uid: String, token: String) {
            if (failSave) throw IOException("offline")
            calls += "save $uid $token"
        }

        override suspend fun forget() {
            calls += "forget"
        }
    }

    private val tokens = FakeTokens()
    private val registration = PushRegistration(tokens)
    private val auth = MutableStateFlow<AuthState>(AuthState.SignedOut)

    private fun TestScope.follow() {
        backgroundScope.launch { registration.follow(auth) }
        runCurrent()
    }

    @Test
    fun `nothing happens for a signed-out cover user`() = runTest {
        follow()

        assertEquals(emptyList<String>(), tokens.calls)
    }

    @Test
    fun `signing in saves the token under that account`() = runTest {
        follow()
        auth.value = AuthState.SignedIn("survivor-1", Role.SURVIVOR)
        runCurrent()

        assertEquals(listOf("save survivor-1 token-1"), tokens.calls)
    }

    @Test
    fun `signing out invalidates the token`() = runTest {
        auth.value = AuthState.SignedIn("survivor-1", Role.SURVIVOR)
        follow()
        auth.value = AuthState.SignedOut
        runCurrent()

        assertEquals(listOf("save survivor-1 token-1", "forget"), tokens.calls)
    }

    @Test
    fun `a different account invalidates the old token before saving a new one`() = runTest {
        auth.value = AuthState.SignedIn("survivor-1", Role.SURVIVOR)
        follow()
        tokens.token = "token-2"
        auth.value = AuthState.SignedIn("trusted-1", Role.TRUSTED)
        runCurrent()

        assertEquals(listOf("save survivor-1 token-1", "forget", "save trusted-1 token-2"), tokens.calls)
    }

    @Test
    fun `an unreadable role while offline keeps the registration`() = runTest {
        auth.value = AuthState.SignedIn("survivor-1", Role.SURVIVOR)
        follow()
        auth.value = AuthState.RoleUnavailable("survivor-1")
        runCurrent()
        auth.value = AuthState.SignedIn("survivor-1", Role.SURVIVOR)
        runCurrent()

        assertEquals(listOf("save survivor-1 token-1"), tokens.calls)
    }

    @Test
    fun `a rotated token is saved for the signed-in account`() = runTest {
        auth.value = AuthState.SignedIn("survivor-1", Role.SURVIVOR)
        follow()
        registration.onNewToken("token-2")

        assertEquals(listOf("save survivor-1 token-1", "save survivor-1 token-2"), tokens.calls)
    }

    @Test
    fun `a rotated token is ignored while signed out`() = runTest {
        follow()
        registration.onNewToken("token-2")

        assertEquals(emptyList<String>(), tokens.calls)
    }

    @Test
    fun `a failed save does not stop later changes`() = runTest {
        tokens.failSave = true
        auth.value = AuthState.SignedIn("survivor-1", Role.SURVIVOR)
        follow()
        auth.value = AuthState.SignedOut
        runCurrent()

        assertEquals(listOf("forget"), tokens.calls)
    }
}
