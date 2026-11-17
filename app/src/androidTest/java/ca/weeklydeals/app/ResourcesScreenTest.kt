package ca.weeklydeals.app

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.repository.ResourceRepository
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.resources.ResourcesScreen
import ca.weeklydeals.app.ui.resources.ResourcesUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResourcesScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun openNowShowsTwentyFourHourServicesAndHidesUnknownHours() {
        val verified = ResourceRepository.DEFAULTS.filter { it.id in setOf("default-winhouse", "default-victim-services") }
        ui.setContent {
            WeeklyDealsTheme {
                ResourcesScreen(ResourcesUiState(directory = verified, isLoading = false), onRefresh = {}, onRetry = {})
            }
        }
        val list = ui.onNodeWithTag("resourcesList")
        list.performScrollToNode(hasTestTag("resource-default-victim-services"))
        ui.onNodeWithText("Hours unknown").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("resourcesOpenNow"))
        ui.onNodeWithTag("resourcesOpenNow").performClick()
        list.performScrollToNode(hasTestTag("resource-default-winhouse"))
        ui.onNodeWithText("Available 24/7").assertIsDisplayed()
        ui.onNodeWithTag("resource-default-victim-services").assertDoesNotExist()
    }

    @Test fun demoGroupedServicesOpenDialerAndWebsite() {
        val intents = mutableListOf<Intent>()
        ui.setContent {
            WeeklyDealsTheme {
                ResourcesScreen(
                    ResourcesUiState(directory = ResourceRepository.DEFAULTS, isLoading = false),
                    onRefresh = {}, onRetry = {}, openIntent = { intents.add(it) },
                )
            }
        }
        val list = ui.onNodeWithTag("resourcesList")
        list.performScrollToNode(hasTestTag("resourceCategory-HOTLINE"))
        ui.onNodeWithTag("resourceCategory-HOTLINE").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("callResource-default-fvil"))
        ui.onNodeWithTag("callResource-default-fvil").performClick()
        list.performScrollToNode(hasTestTag("websiteResource-default-fvil"))
        ui.onNodeWithTag("websiteResource-default-fvil").performClick()
        ui.runOnIdle {
            assertEquals(2, intents.size)
            assertEquals(Intent.ACTION_DIAL, intents[0].action)
            assertEquals("tel:3101818", intents[0].data.toString())
            assertEquals(Intent.ACTION_VIEW, intents[1].action)
            assertEquals("https://www.alberta.ca/family-violence", intents[1].data.toString())
        }
        list.performScrollToNode(hasTestTag("resourceCategory-SHELTER"))
        ui.onNodeWithTag("resourceCategory-SHELTER").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("resource-default-winhouse"))
        ui.onNodeWithText("WIN House").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("resourceCategory-CRISIS"))
        ui.onNodeWithTag("resourceCategory-CRISIS").assertIsDisplayed()
    }

    @Test fun dashboardOpensResourcesWithRefreshAndQuickExit() {
        var refreshed = false
        var exited = false
        ui.setContent {
            WeeklyDealsTheme {
                DashboardScreen(
                    onQuickExit = { exited = true },
                    resourcesState = ResourcesUiState(ResourceRepository.DEFAULTS, isLoading = false),
                    onRefreshResources = { refreshed = true },
                )
            }
        }
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Resources"))
        ui.onNodeWithText("Resources").performClick()
        ui.onNodeWithText("Find local support").assertIsDisplayed()
        ui.onNodeWithTag("refreshResources").performClick()
        ui.runOnIdle { assertTrue(refreshed) }
        ui.onNodeWithText("Quick Exit").performClick()
        ui.runOnIdle { assertTrue(exited) }
    }
}
