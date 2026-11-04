package ca.weeklydeals.app

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.location.LocationReading
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationResult
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.nearby.NearbyCategory
import ca.weeklydeals.app.data.nearby.NearbyPlace
import ca.weeklydeals.app.data.nearby.NearbyPlacesSource
import ca.weeklydeals.app.data.nearby.NearbyServicesRepository
import ca.weeklydeals.app.data.nearby.SearchCenter
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.nearby.NearbyMapContent
import ca.weeklydeals.app.ui.nearby.NearbyServicesActions
import ca.weeklydeals.app.ui.nearby.NearbyServicesScreen
import ca.weeklydeals.app.ui.nearby.NearbyServicesViewModel
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Demo test for 48.5 on a real encrypted database: the map near the phone, both filters, Call
 * and Get directions from a marker, and saved results when offline. The Google Map is swapped
 * for buttons (it needs Play services and a key) and the network for a fake source. Fake
 * places and 555 numbers only.
 */
@RunWith(AndroidJUnit4::class)
class NearbyServicesTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val filename = "nearby-test-${UUID.randomUUID()}.db"
    private val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private lateinit var db: DealsDatabase

    private val hospital = NearbyPlace("osm:way/1", NearbyCategory.HOSPITAL, "Test General Hospital",
        "1 Test Street, Edmonton", "780-555-0100", 53.5470, -113.4938)
    private val police = NearbyPlace("osm:node/2", NearbyCategory.POLICE, "Test Police Station",
        "2 Test Avenue, Edmonton", "780-555-0142", 53.5500, -113.4938)

    private var online = true
    private val source = object : NearbyPlacesSource {
        override val attribution = "OpenStreetMap"
        override suspend fun search(center: SearchCenter, radiusMeters: Int): List<NearbyPlace> =
            if (online) listOf(police, hospital) else throw IOException("offline")
    }
    private val location = object : LocationRepository {
        override suspend fun refresh() = LocationResult.Success(LocationReading(53.5461, -113.4938, 10.0, 1L))
        override suspend fun lastKnown(): LocationReading? = null
        override fun observeLastKnown(): Flow<LocationReading?> = flowOf(null)
    }

    /** Stands in for the Google Map: one button per marker. */
    private val fakeMap: NearbyMapContent = { model, onSelect, modifier ->
        Column(modifier.testTag("fakeMap")) {
            Text("centre ${model.center?.latitude}")
            model.places.forEach { place ->
                TextButton(onClick = { onSelect(place.id) }, modifier = Modifier.testTag("marker-${place.id}")) {
                    Text(place.name.orEmpty())
                }
            }
        }
    }

    @Before fun setUp() {
        db = DealsDatabase.open(context, key, filename)
    }

    @After fun tearDown() {
        db.close()
        context.deleteDatabase(filename)
        key.fill(0)
    }

    private fun showScreen(intents: MutableList<List<Intent>>) {
        val repository = NearbyServicesRepository(listOf(source), db.nearbyPlaceDao)
        val viewModel = NearbyServicesViewModel(location, repository)
        ui.setContent {
            WeeklyDealsTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                NearbyServicesScreen(
                    state = state,
                    actions = NearbyServicesActions(
                        onToggleHospitals = viewModel::onToggleHospitals,
                        onTogglePolice = viewModel::onTogglePolice,
                        onSearchAgain = viewModel::refresh,
                        onSelect = viewModel::onPlaceSelected,
                        onOpen = { intents += it },
                    ),
                    mapContent = fakeMap,
                )
            }
        }
        ui.runOnIdle { viewModel.onPermissionChecked(granted = true, precise = true) }
    }

    @Test fun demoMapFiltersCallDirectionsAndSavedResults() {
        val intents = mutableListOf<List<Intent>>()
        showScreen(intents)

        // 1. The map is centred on the phone and both kinds are on it and in the list.
        ui.onNodeWithText("centre 53.5461").assertIsDisplayed()
        ui.onNodeWithTag("marker-${hospital.id}").assertIsDisplayed()
        ui.onNodeWithTag("marker-${police.id}").assertIsDisplayed()
        ui.onNodeWithTag("nearbySource").assertIsDisplayed()

        // 2. Each filter hides its markers and list items.
        ui.onNodeWithTag("nearbyFilterPolice").assertIsSelected().performClick()
        ui.onNodeWithTag("nearbyFilterPolice").assertIsNotSelected()
        ui.onNodeWithTag("marker-${police.id}").assertDoesNotExist()
        ui.onNodeWithTag("nearbyPlace-${police.id}").assertDoesNotExist()
        ui.onNodeWithTag("nearbyFilterHospitals").performClick()
        ui.onNodeWithTag("nearbyEmpty").assertIsDisplayed()
        ui.onNodeWithTag("nearbyFilterHospitals").performClick()
        ui.onNodeWithTag("nearbyFilterPolice").performClick()

        // 3. A marker selects its place; Call and Get directions open other apps.
        ui.onNodeWithTag("marker-${hospital.id}").performClick()
        ui.onNodeWithTag("nearbyList").performScrollToNode(hasTestTag("nearbyCall-${hospital.id}"))
        ui.onNodeWithTag("nearbyPlace-${hospital.id}").assertIsSelected()
        ui.onNodeWithText("780-555-0100").assertIsDisplayed()
        ui.onNodeWithTag("nearbyCall-${hospital.id}").performClick()
        ui.onNodeWithTag("nearbyDirections-${hospital.id}").performClick()
        ui.runOnIdle {
            assertEquals(Intent.ACTION_DIAL, intents[0].single().action)
            assertEquals("tel:7805550100", intents[0].single().data.toString())
            assertEquals("google.navigation", intents[1][0].data!!.scheme)
            assertEquals("geo", intents[1][1].data!!.scheme)
        }

        // 4. Offline, Search again keeps the saved results and says when they're from.
        online = false
        ui.onNodeWithTag("nearbySearchAgain").performClick()
        ui.onNodeWithTag("nearbyList").performScrollToNode(hasTestTag("nearbySavedNote"))
        ui.onNodeWithTag("nearbySavedNote").assertIsDisplayed()
        ui.onNodeWithText("Saved results from", substring = true).assertIsDisplayed()
        ui.onNodeWithTag("nearbyList").performScrollToNode(hasTestTag("nearbyPlace-${police.id}"))
        ui.onNodeWithTag("nearbyPlace-${police.id}").assertIsDisplayed()
    }

    @Test fun placeWithoutPhoneCannotBeCalled() {
        val noPhone = hospital.copy(id = "osm:node/9", phone = null)
        ui.setContent {
            WeeklyDealsTheme {
                NearbyServicesScreen(
                    state = ca.weeklydeals.app.ui.nearby.NearbyServicesUiState(places = listOf(noPhone)),
                    actions = NearbyServicesActions(),
                    mapContent = fakeMap,
                )
            }
        }
        ui.onNodeWithTag("nearbyCall-${noPhone.id}").assertIsNotEnabled()
        ui.onNodeWithText("No phone number listed").assertIsDisplayed()
    }

    @Test fun dashboardTileAndSafetyPlanBothOpenTheMap() {
        ui.setContent {
            WeeklyDealsTheme {
                DashboardScreen(
                    onQuickExit = {},
                    nearbyServicesContent = { modifier -> Text("nearby map here", modifier.testTag("nearbyContent")) },
                    preparationContent = { _, links, modifier ->
                        TextButton(onClick = links.openServices, modifier = modifier.testTag("planOpenServices")) {
                            Text("See more services")
                        }
                    },
                )
            }
        }
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Nearby services"))
        ui.onNodeWithText("Nearby services").performClick()
        ui.onNodeWithTag("nearbyContent").assertIsDisplayed()
        ui.onNodeWithText("Hospitals and police near you").assertIsDisplayed()
        ui.onNodeWithTag("nearbyServicesBack").performClick()

        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Safety Plan"))
        ui.onNodeWithText("Safety Plan").performClick()
        ui.onNodeWithTag("planOpenServices").performClick()
        ui.onNodeWithTag("nearbyContent").assertIsDisplayed()
        // Back returns to the plan, not the home screen.
        ui.onNodeWithTag("nearbyServicesBack").performClick()
        ui.onNodeWithTag("planOpenServices").assertIsDisplayed()
    }
}
