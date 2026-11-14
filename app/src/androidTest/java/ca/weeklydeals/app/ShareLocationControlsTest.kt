package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.location.LocationAudience
import ca.weeklydeals.app.data.location.LocationViewer
import ca.weeklydeals.app.ui.location.ShareLocationScreen
import ca.weeklydeals.app.ui.location.ShareLocationUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Backlog 57.1: choose specific trusted contacts, the support staff, or both; off by default. */
@RunWith(AndroidJUnit4::class)
class ShareLocationControlsTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(state: ShareLocationUiState, events: MutableList<String> = mutableListOf()) {
        compose.setContent {
            WeeklyDealsTheme {
                ShareLocationScreen(
                    state = state,
                    onUpdateClick = {},
                    onRationaleAccept = {},
                    onRationaleDismiss = {},
                    onOpenSettings = {},
                    onStopSharing = {},
                    onSendAlertClick = {},
                    onAlertConfirm = {},
                    onAlertDismiss = {},
                    onSharingToggled = { events += "sharing:$it" },
                    onViewerToggled = { events += "viewer:$it" },
                    onAdminsToggled = { events += "admins" },
                    onRetryViewers = { events += "retry" },
                )
            }
        }
    }

    private val base = ShareLocationUiState(
        canShare = true,
        canControlSharing = true,
        viewers = listOf(LocationViewer("trusted-a", "Sam Rivera"), LocationViewer("trusted-b", "Contact · b2c3")),
    )

    @Test
    fun offByDefaultWithNobodyTicked() {
        show(base)

        compose.onNodeWithTag("locationSharingSwitch").performScrollTo().assertIsOff()
        compose.onNodeWithTag("audienceAdmins").assertIsOff()
        compose.onNodeWithTag("audienceViewer-trusted-a").assertIsOff()
        compose.onNodeWithText("Sam Rivera").assertIsDisplayed()
        compose.onNodeWithText("Support staff").assertIsDisplayed()
    }

    @Test
    fun tickingPeopleAndTheSwitchReportsEachChoice() {
        val events = mutableListOf<String>()
        show(base, events)

        compose.onNodeWithTag("audienceViewer-trusted-b").performScrollTo().performClick()
        compose.onNodeWithTag("audienceAdmins").performScrollTo().performClick()
        compose.onNodeWithTag("locationSharingSwitch").performScrollTo().performClick()

        compose.runOnIdle { assertEquals(listOf("viewer:trusted-b", "admins", "sharing:true"), events) }
    }

    @Test
    fun theChosenPeopleShowTickedWhileSharing() {
        show(base.copy(sharingOn = true, audience = LocationAudience(setOf("trusted-a"), admins = false)))

        compose.onNodeWithTag("locationSharingSwitch").performScrollTo().assertIsOn()
        compose.onNodeWithTag("audienceViewer-trusted-a").assertIsOn()
        compose.onNodeWithTag("audienceViewer-trusted-b").assertIsOff()
        compose.onNodeWithTag("audienceAdmins").assertIsOff()
        compose.onNodeWithText("Checking nearby store prices", substring = true).assertIsDisplayed()
    }

    @Test
    fun noPairedContactsSaysHowToAddOne() {
        show(base.copy(viewers = emptyList()))

        compose.onNodeWithTag("audienceNoContacts").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aFailedContactListOffersRetry() {
        val events = mutableListOf<String>()
        show(base.copy(viewers = emptyList(), viewersFailed = true), events)

        compose.onNodeWithText("Try again").performScrollTo().performClick()

        compose.runOnIdle { assertEquals(listOf("retry"), events) }
    }

    @Test
    fun hiddenWithoutTheSharingControl() {
        show(base.copy(canControlSharing = false))

        compose.onNodeWithTag("locationSharingControls").assertDoesNotExist()
    }
}
