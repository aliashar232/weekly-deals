package ca.weeklydeals.app

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.trusted.TrustedAlert
import ca.weeklydeals.app.data.trusted.TrustedAlertLocation
import ca.weeklydeals.app.data.trusted.TrustedAlertStatus
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import ca.weeklydeals.app.ui.trusted.SupportedPersonUiModel
import ca.weeklydeals.app.ui.trusted.TrustedDashboardScreen
import ca.weeklydeals.app.ui.trusted.TrustedDashboardUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An alert's position says how old it is when it was not a fresh fix (design doc 3.1.1, 12.3). */
@RunWith(AndroidJUnit4::class)
class TrustedAlertLocationTest {
    @get:Rule
    val compose = createComposeRule()

    private val survivor = "fakeSurvivor7f3a"
    private val person = SupportedPersonUiModel("pairing-1", "conversation-1", emptyList(), survivor)

    private fun alert(id: String, location: TrustedAlertLocation) =
        TrustedAlert(id, survivor, 1_760_000_000_000L, TrustedAlertStatus.ACTIVE, acknowledgedByMe = false, location = location)

    @Test
    fun freshLastSharedAndLastKnownPositionsAreLabelledDifferently() {
        val taken = 1_759_999_000_000L
        compose.setContent {
            WeeklyDealsTheme {
                TrustedDashboardScreen(
                    state = TrustedDashboardUiState(
                        people = listOf(person),
                        loading = false,
                        selectedPairingId = person.pairingId,
                        alerts = listOf(
                            alert("fresh", TrustedAlertLocation(53.5, -113.5, 10.0, lastShared = false, recordedAt = null)),
                            alert("shared", TrustedAlertLocation(53.4, -113.4, 10.0, lastShared = true, recordedAt = taken)),
                            alert("known", TrustedAlertLocation(53.3, -113.3, 10.0, lastShared = false, recordedAt = taken, lastKnown = true)),
                        ),
                    ),
                    onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
                    mapContent = { _, modifier -> Box(modifier) },
                )
            }
        }
        compose.onNodeWithTag("trustedAlertLocation-fresh").performScrollTo().assertIsDisplayed()
            .assertTextContains("Location: 53.50000, -113.50000", substring = true)
        compose.onNodeWithTag("trustedAlertLocation-shared").performScrollTo()
            .assertTextContains("Last shared location (", substring = true)
        compose.onNodeWithTag("trustedAlertLocation-known").performScrollTo().assertIsDisplayed()
            .assertTextContains("Last known location (", substring = true)
            .assertTextContains("53.30000, -113.30000", substring = true)
    }
}
