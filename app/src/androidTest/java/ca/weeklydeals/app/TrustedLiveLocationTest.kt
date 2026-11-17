package ca.weeklydeals.app

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.trusted.TrustedLiveLocation
import ca.weeklydeals.app.ui.admin.MapPin
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import ca.weeklydeals.app.ui.trusted.LiveLocationState
import ca.weeklydeals.app.ui.trusted.SupportedPersonUiModel
import ca.weeklydeals.app.ui.trusted.TrustedDashboardScreen
import ca.weeklydeals.app.ui.trusted.TrustedDashboardUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** #57: the trusted person sees the survivor's live location only while it is shared with them. */
@RunWith(AndroidJUnit4::class)
class TrustedLiveLocationTest {
    @get:Rule
    val compose = createComposeRule()

    private val person = SupportedPersonUiModel(
        pairingId = "pairing-1",
        conversationId = "conversation-1",
        sharedFields = emptyList(),
        survivorUid = "fakeSurvivor7f3a",
    )
    private val location = TrustedLiveLocation(53.5461, -113.4938, 12.0, 1_760_000_000_000L)
    private val pins = mutableListOf<List<MapPin>>()

    private fun show(live: LiveLocationState): androidx.compose.runtime.MutableState<LiveLocationState> {
        val state = mutableStateOf(live)
        compose.setContent {
            WeeklyDealsTheme {
                TrustedDashboardScreen(
                    state = TrustedDashboardUiState(
                        people = listOf(person),
                        loading = false,
                        selectedPairingId = person.pairingId,
                        liveLocation = state.value,
                    ),
                    onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
                    mapContent = { shown, modifier -> pins += shown; Box(modifier) },
                )
            }
        }
        return state
    }

    @Test
    fun sharedLocationShowsMapCoordinatesAndOpenInMaps() {
        show(LiveLocationState.Shared(location))
        compose.onNodeWithText("Live location").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("trustedLiveMap").assertExists()
        compose.onNodeWithTag("trustedLiveCoordinates").performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("53.54610, -113.49380 (±12 m)").assertIsDisplayed()
        compose.onNodeWithTag("trustedLiveUpdated").assertExists()
        compose.onNodeWithTag("trustedLiveOpenMap").performScrollTo().assertIsDisplayed()
        val pin = pins.last().single()
        assertEquals(53.5461, pin.latitude, 0.0)
        assertEquals(-113.4938, pin.longitude, 0.0)
    }

    @Test
    fun revokedShareRemovesTheLocationFromScreen() {
        val state = show(LiveLocationState.Shared(location))
        compose.onNodeWithTag("trustedLiveCoordinates").assertExists()

        state.value = LiveLocationState.NotShared
        compose.waitForIdle()

        compose.onNodeWithTag("trustedLiveNotShared").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("trustedLiveCoordinates").assertDoesNotExist()
        compose.onNodeWithTag("trustedLiveMap").assertDoesNotExist()
        compose.onNodeWithTag("trustedLiveOpenMap").assertDoesNotExist()
    }

    @Test
    fun checkingStateShowsNoPosition() {
        show(LiveLocationState.Checking)
        compose.onNodeWithTag("trustedLiveChecking").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("trustedLiveMap").assertDoesNotExist()
    }
}
