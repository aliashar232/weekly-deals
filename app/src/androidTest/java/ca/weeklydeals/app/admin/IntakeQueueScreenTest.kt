package ca.weeklydeals.app.admin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.checkin.FakeIntakeRepository
import ca.weeklydeals.app.ui.admin.AdminDashboardScreen
import ca.weeklydeals.app.ui.admin.AdminTab
import ca.weeklydeals.app.ui.admin.DashboardActions
import ca.weeklydeals.app.ui.admin.DashboardUiState
import ca.weeklydeals.app.ui.admin.IntakeQueueActions
import ca.weeklydeals.app.ui.admin.IntakeQueueTab
import ca.weeklydeals.app.ui.admin.IntakeQueueViewModel
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** #128 on a device: the Check-ins tab with Saad's fictional sample intakes. */
@RunWith(AndroidJUnit4::class)
class IntakeQueueScreenTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ViewModelStore()
    private val now = System.currentTimeMillis()

    @After fun tearDown() {
        ui.runOnIdle { store.clear() }
    }

    private fun show() {
        lateinit var vm: IntakeQueueViewModel
        ui.runOnIdle {
            vm = IntakeQueueViewModel(FakeIntakeRepository(now = { now }), staffId = "staff-1", sample = true)
            store.put("intake", vm)
            vm.start()
        }
        ui.setContent {
            var tab by remember { mutableStateOf(AdminTab.Users) }
            val state by vm.state.collectAsStateWithLifecycle()
            WeeklyDealsTheme {
                AdminDashboardScreen(
                    state = DashboardUiState(loading = false, tab = tab),
                    now = now,
                    actions = DashboardActions(onSelectTab = { tab = it }),
                    mapContent = { _, _ -> },
                    checkInsContent = {
                        IntakeQueueTab(
                            state = state,
                            now = now,
                            staffId = "staff-1",
                            staffNames = emptyMap(),
                            actions = IntakeQueueActions(
                                onSelect = vm::select,
                                onClaim = vm::claim,
                                onMarkContacted = vm::markContacted,
                                onClose = vm::close,
                                onRaiseTier = vm::raiseTier,
                            ),
                        )
                    },
                    checkInsCount = state.intakes.size,
                )
            }
        }
    }

    @Test
    fun urgentCheckInIsFirstAndClaimingShowsWhoClaimedIt() {
        show()
        ui.onNodeWithTag("adminTab_CheckIns").performClick()

        ui.onNodeWithTag("intakeSampleBanner").assertIsDisplayed()
        ui.onNodeWithTag("intakeRow_demo-intake-urgent").assertIsDisplayed()
        ui.onNodeWithText(context.getString(R.string.intake_rule_r1)).assertExists()

        ui.onNodeWithTag("intakeRow_demo-intake-urgent").performClick()
        ui.onNodeWithTag("intakeSafeContact").assertIsDisplayed()
        ui.onNodeWithText(context.getString(R.string.intake_contact_none)).assertIsDisplayed()
        ui.onNodeWithTag("intakeRaise_PRIORITY").assertDoesNotExist()
        ui.onNodeWithTag("intakeClaim").performClick()

        ui.waitUntil(5_000) { runCatching { ui.onNodeWithTag("intakeContacted").assertExists() }.isSuccess }
        ui.onNodeWithText(context.getString(R.string.intake_claimed_by_you), substring = true).assertExists()
    }

    @Test
    fun priorityCheckInOffersOnlyARaiseToUrgentAndShowsTheCodeWord() {
        show()
        ui.onNodeWithTag("adminTab_CheckIns").performClick()
        ui.onNodeWithTag("intakeRow_demo-intake-priority").performClick()

        ui.onNodeWithText(context.getString(R.string.intake_contact_code, "amber")).assertIsDisplayed()
        ui.onNodeWithTag("intakeRaise_STANDARD").assertDoesNotExist()
        ui.onNodeWithTag("intakeRaise_URGENT").performScrollTo().performClick()

        ui.waitUntil(5_000) { runCatching { ui.onNodeWithTag("intakeRaise_URGENT").assertDoesNotExist() }.isSuccess }
        ui.onNodeWithTag("intakeBack").performScrollTo().performClick()
        ui.onNodeWithTag("intakeRow_demo-intake-priority").assertIsDisplayed()
    }
}
