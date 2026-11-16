package ca.weeklydeals.app.admin

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.admin.AdminRepository
import ca.weeklydeals.app.data.admin.AlertEntry
import ca.weeklydeals.app.data.admin.AlertMedical
import ca.weeklydeals.app.data.admin.CaseCounts
import ca.weeklydeals.app.data.admin.CasePriority
import ca.weeklydeals.app.data.admin.CaseTier
import ca.weeklydeals.app.data.admin.LiveLocationEntry
import ca.weeklydeals.app.data.admin.StaffProfile
import ca.weeklydeals.app.data.admin.UserStatus
import ca.weeklydeals.app.data.admin.UserStatusEntry
import ca.weeklydeals.app.data.auth.AdminMfaRepository
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.auth.MfaChallenge
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.auth.TotpEnrollment
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.ui.admin.AdminDashboardScreen
import ca.weeklydeals.app.ui.admin.AdminEnrollmentScreen
import ca.weeklydeals.app.ui.admin.AdminRoute
import ca.weeklydeals.app.ui.admin.AdminTab
import ca.weeklydeals.app.ui.admin.DashboardActions
import ca.weeklydeals.app.ui.admin.DashboardUiState
import ca.weeklydeals.app.ui.admin.EnrollmentUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdminScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = 1_760_000_000_000L
    private val day = 24L * 60 * 60 * 1000
    private val noMap: @androidx.compose.runtime.Composable (List<ca.weeklydeals.app.ui.admin.MapPin>, androidx.compose.ui.Modifier) -> Unit =
        { _, modifier -> Box(modifier) }

    @Test
    fun nonAdminSeesOnlyTheBlockScreenAndNoDataIsRead() {
        val repository = RecordingRepository()
        val mfa = RecordingMfa()
        var exited = false
        compose.setContent {
            WeeklyDealsTheme {
                AdminRoute(
                    authState = AuthState.SignedIn("u1", Role.SURVIVOR),
                    repository = repository,
                    mfa = mfa,
                    onExit = { exited = true },
                )
            }
        }

        compose.onNodeWithTag("adminBlocked").assertIsDisplayed()
        compose.onNodeWithText("Admin dashboard").assertDoesNotExist()
        compose.onNodeWithTag("adminExit").performClick()
        compose.runOnIdle {
            assertTrue(exited)
            assertTrue(repository.calls.isEmpty())
            assertTrue(mfa.calls.isEmpty())
        }
    }

    @Test
    fun userListShowsInDangerChip() {
        compose.setContent {
            WeeklyDealsTheme {
                AdminDashboardScreen(
                    state = DashboardUiState(
                        loading = false,
                        users = listOf(
                            UserStatusEntry("user-a1b2", UserStatus.IN_DANGER, now - 60_000, "alert1", null),
                            UserStatusEntry("user-c3d4", UserStatus.SAFE, now - 600_000, null, null),
                        ),
                    ),
                    now = now,
                    actions = DashboardActions(),
                    mapContent = noMap,
                )
            }
        }

        compose.onNodeWithTag("adminUserRow_user-a1b2").assertIsDisplayed()
        compose.onNodeWithTag("adminStatus_user-a1b2", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("In danger").assertIsDisplayed()
        compose.onNodeWithText("Safe").assertIsDisplayed()
        compose.onNodeWithText("User …a1b2").assertIsDisplayed()
    }

    /** Backlog 62.1-62.3: counts on top, urgent cases first and highlighted, medical badge. */
    @Test
    fun casePriorityShowsCountsTiersAndMedicalBadge() {
        val users = listOf(
            UserStatusEntry("user-act1", UserStatus.IN_DANGER, now - 5 * day, "alert1", null),
            UserStatusEntry("user-rec2", UserStatus.SAFE, now - 3 * day, null, null),
            UserStatusEntry("user-qui3", UserStatus.SAFE, now - 60_000, null, null),
        )
        val alert = AlertEntry("alert1", "user-act1", "active", null, now - 120_000)
        compose.setContent {
            WeeklyDealsTheme {
                AdminDashboardScreen(
                    state = DashboardUiState(
                        loading = false,
                        users = users,
                        alerts = listOf(
                            ca.weeklydeals.app.ui.admin.AlertUiModel(
                                alert,
                                position = null,
                                fromLiveLocation = false,
                                medical = AlertMedical(allergies = "Penicillin"),
                            ),
                        ),
                        priorities = mapOf(
                            "user-act1" to CasePriority(CaseTier.ACTIVE_ALERT, alert.createdAt),
                            "user-rec2" to CasePriority(CaseTier.RECENT_ALERT, now - 2 * day),
                            "user-qui3" to CasePriority(CaseTier.QUIET, null),
                        ),
                        counts = CaseCounts(openAlerts = 1, inDanger = 1, activeThisWeek = 3, totalUsers = 3),
                    ),
                    now = now,
                    actions = DashboardActions(),
                    mapContent = noMap,
                )
            }
        }

        compose.onNodeWithTag("adminCaseCounts").assertIsDisplayed()
        compose.onNodeWithText("Open alerts").assertIsDisplayed()
        compose.onNodeWithText("Users in danger").assertIsDisplayed()
        compose.onNodeWithText("3 of 3").assertIsDisplayed()
        compose.onNodeWithText("Active alert · sent 2 min ago", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("adminCaseTier_user-rec2", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("adminCaseTier_user-qui3", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("adminMedicalBadge_user-act1", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("adminMedicalBadge_user-rec2", useUnmergedTree = true).assertDoesNotExist()
    }

    /** Backlog 62.3: the case page opens with the alert's emergency details. */
    @Test
    fun activeCaseDetailShowsEmergencyCardWithMedicalFields() {
        val alert = AlertEntry("alert1", "user-act1", "active", null, now - 120_000)
        compose.setContent {
            WeeklyDealsTheme {
                AdminDashboardScreen(
                    state = DashboardUiState(
                        loading = false,
                        users = listOf(UserStatusEntry("user-act1", UserStatus.IN_DANGER, now, "alert1", null)),
                        alerts = listOf(
                            ca.weeklydeals.app.ui.admin.AlertUiModel(
                                alert,
                                position = LocationReading(53.5461, -113.4938, 12.0, now - 120_000),
                                fromLiveLocation = false,
                                medical = AlertMedical(allergies = "Penicillin", medications = "Inhaler"),
                            ),
                        ),
                        priorities = mapOf("user-act1" to CasePriority(CaseTier.ACTIVE_ALERT, alert.createdAt)),
                        selectedUid = "user-act1",
                    ),
                    now = now,
                    actions = DashboardActions(),
                    mapContent = noMap,
                )
            }
        }

        compose.onNodeWithTag("adminEmergencyCard").assertIsDisplayed()
        compose.onNodeWithText("Emergency information").assertIsDisplayed()
        compose.onNodeWithText("At alert: 53.54610, -113.49380 (±12 m)").assertIsDisplayed()
        compose.onNodeWithText("Penicillin").assertIsDisplayed()
        compose.onNodeWithText("Inhaler").assertIsDisplayed()
        compose.onNodeWithText("Conditions").assertDoesNotExist()
    }

    @Test
    fun caseWithoutAnActiveAlertHasNoEmergencyCard() {
        compose.setContent {
            WeeklyDealsTheme {
                AdminDashboardScreen(
                    state = DashboardUiState(
                        loading = false,
                        users = listOf(UserStatusEntry("user-rec2", UserStatus.SAFE, now, null, null)),
                        priorities = mapOf("user-rec2" to CasePriority(CaseTier.RECENT_ALERT, now - day)),
                        selectedUid = "user-rec2",
                    ),
                    now = now,
                    actions = DashboardActions(),
                    mapContent = noMap,
                )
            }
        }

        compose.onNodeWithTag("adminUserDetail").assertIsDisplayed()
        compose.onNodeWithTag("adminEmergencyCard").assertDoesNotExist()
    }

    @Test
    fun userDetailShowsStaffCardAndLocationText() {
        val staff = StaffProfile("admin1", "Jordan Lee", "Case worker", "+1 403 555 0100", "jordan@example.org")
        compose.setContent {
            WeeklyDealsTheme {
                AdminDashboardScreen(
                    state = DashboardUiState(
                        adminUid = "admin1",
                        loading = false,
                        users = listOf(UserStatusEntry("user-a1b2", UserStatus.SAFE, now, null, "admin1")),
                        staff = mapOf("admin1" to staff),
                        selectedUid = "user-a1b2",
                        selectedLocation = LiveLocationEntry("user-a1b2", LocationReading(51.045, -114.07, 10.0, now - 30_000)),
                    ),
                    now = now,
                    actions = DashboardActions(),
                    mapContent = noMap,
                )
            }
        }

        compose.onNodeWithTag("adminStaffCard").assertIsDisplayed()
        compose.onNodeWithText("Jordan Lee").assertIsDisplayed()
        compose.onNodeWithText("Phone: +1 403 555 0100").assertIsDisplayed()
        compose.onNodeWithText("51.04500, -114.07000 (±10 m)").assertExists()
    }

    @Test
    fun resolveButtonReportsTheAlert() {
        val resolved = mutableListOf<String>()
        compose.setContent {
            WeeklyDealsTheme {
                AdminDashboardScreen(
                    state = DashboardUiState(
                        loading = false,
                        tab = AdminTab.Alerts,
                        alerts = listOf(
                            ca.weeklydeals.app.ui.admin.AlertUiModel(
                                AlertEntry("alert1", "user-a1b2", "active", null, now - 60_000),
                                position = null,
                                fromLiveLocation = false,
                            ),
                        ),
                    ),
                    now = now,
                    actions = DashboardActions(onResolveAlert = { resolved += it }),
                    mapContent = noMap,
                )
            }
        }

        compose.onNodeWithTag("adminAlertRow_alert1").assertIsDisplayed()
        compose.onNodeWithTag("adminResolve_alert1").performClick()
        compose.runOnIdle { assertEquals(listOf("alert1"), resolved) }
    }

    @Test
    fun enrollmentShowsSecretAndSendsCode() {
        val codes = mutableListOf<String>()
        compose.setContent {
            WeeklyDealsTheme {
                AdminEnrollmentScreen(
                    state = EnrollmentUiState(secretKey = "JBSWY3DPEHPK3PXP", qrCodeUri = "otpauth://totp/x"),
                    onConfirm = { codes += it },
                    onRetry = {},
                    onSkip = {},
                    onExit = {},
                )
            }
        }

        compose.onNodeWithTag("adminMfaEnroll").assertIsDisplayed()
        compose.onNodeWithText("JBSWY3DPEHPK3PXP").assertIsDisplayed()
        compose.onNodeWithTag("adminMfaCode").performTextInput("123456")
        compose.onNodeWithTag("adminMfaConfirm").performClick()
        compose.runOnIdle { assertEquals(listOf("123456"), codes) }
    }

    @Test
    fun loginCodeStepUsesGenericWordingAndSendsCode() {
        val codes = mutableListOf<String>()
        compose.setContent {
            WeeklyDealsTheme {
                ca.weeklydeals.app.ui.auth.AuthScreen(
                    mode = ca.weeklydeals.app.ui.auth.AuthMode.Login,
                    onBack = {}, onSwitchMode = {},
                    onCreateAccount = { _, _, _, _, _ -> }, onLogin = { _, _ -> }, onForgotPassword = {},
                    mfaPending = true,
                    onSubmitMfaCode = { codes += it },
                )
            }
        }

        compose.onNodeWithText("Enter the 6-digit code from your authenticator app.").assertIsDisplayed()
        compose.onNodeWithText("admin", substring = true, ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithTag("Verification code").performTextInput("654321")
        compose.onNodeWithTag("authMfaSubmit").performClick()
        compose.runOnIdle { assertEquals(listOf("654321"), codes) }
    }

    private class RecordingRepository : AdminRepository {
        val calls = mutableListOf<String>()
        override fun observeUserStatuses(): Flow<List<UserStatusEntry>> = flowOf<List<UserStatusEntry>>(emptyList()).also { calls += "users" }
        override fun observeActiveAlerts(): Flow<List<AlertEntry>> = flowOf<List<AlertEntry>>(emptyList()).also { calls += "alerts" }
        override fun observeLiveLocation(uid: String): Flow<LiveLocationEntry?> = flowOf<LiveLocationEntry?>(null).also { calls += "live" }
        override fun observeStaff(): Flow<Map<String, StaffProfile>> = flowOf<Map<String, StaffProfile>>(emptyMap()).also { calls += "staff" }
        override fun observeRecentAlerts(sinceMillis: Long): Flow<List<AlertEntry>> = flowOf<List<AlertEntry>>(emptyList()).also { calls += "recent" }
        override fun observeAlertMedical(alertId: String): Flow<AlertMedical?> = flowOf<AlertMedical?>(null).also { calls += "medical" }
        override suspend fun resolveAlert(alertId: String): Boolean = true.also { calls += "resolve" }
        override suspend fun assignStaff(survivorUid: String, staffUid: String): Boolean = true.also { calls += "assign" }
    }

    private class RecordingMfa : AdminMfaRepository {
        val calls = mutableListOf<String>()
        override suspend fun resolveSignIn(challenge: MfaChallenge, code: String): AuthResult<Role> =
            AuthResult.Success(Role.ADMIN).also { calls += "resolve" }
        override suspend fun hasSecondFactor(): Boolean = true.also { calls += "has" }
        override suspend fun isSecondFactorRequired(): Boolean = true.also { calls += "required" }
        override suspend fun startTotpEnrollment(): AuthResult<TotpEnrollment> =
            AuthResult.Success(object : TotpEnrollment {
                override val sharedSecretKey = "K"
                override val qrCodeUri = "otpauth://totp/x"
            }).also { calls += "start" }
        override suspend fun finishTotpEnrollment(enrollment: TotpEnrollment, code: String): AuthResult<Unit> =
            AuthResult.Success(Unit).also { calls += "finish" }
    }
}
