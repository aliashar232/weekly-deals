package ca.weeklydeals.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.ui.auth.AuthMode
import ca.weeklydeals.app.ui.auth.FormMessage
import ca.weeklydeals.app.ui.auth.AuthScreen
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiStateTest {
    @get:Rule val ui = createComposeRule()

    @Test fun busyLocksSubmissionButKeepsBackAvailable() {
        ui.setContent {
            WeeklyDealsTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    AuthScreen(
                        mode = AuthMode.Login,
                        onBack = {},
                        onSwitchMode = {},
                        onCreateAccount = { _, _, _, _, _ -> },
                        onLogin = { _, _ -> },
                        onForgotPassword = {},
                        busy = true,
                    )
                }
            }
        }
        ui.onNodeWithTag("authSubmit").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithTag("authBusy").assertIsDisplayed()
        ui.onNodeWithContentDescription("Back to Weekly Deals").assertHasClickAction()
        screenshot("09-login-loading")
    }

    @Test fun immediateFailureWithoutStatusChangeLeavesRetryAvailable() {
        var attempts = 0
        ui.setContent {
            WeeklyDealsTheme {
                AuthScreen(
                    mode = AuthMode.Login, onBack = {}, onSwitchMode = {},
                    onCreateAccount = { _, _, _, _, _ -> }, onLogin = { _, _ -> attempts++ },
                    onForgotPassword = {}, message = FormMessage(ca.weeklydeals.app.ui.text.UiText.Resource(R.string.auth_retry)),
                )
            }
        }
        ui.onNodeWithTag("Email address").performTextInput("designer@example.com")
        ui.onNodeWithTag("Password").performTextInput("samplepass")
        ui.onNodeWithTag("authSubmit").performScrollTo().performClick()
        ui.onNodeWithTag("authMessage").assertIsDisplayed()
        ui.onNodeWithTag("authSubmit").assertIsEnabled().performClick()
        ui.runOnIdle { check(attempts == 2) }
    }

    @Test fun searchFiltersDealsAndShowsEmptyState() {
        var query by mutableStateOf("")
        var submittedQuery by mutableStateOf("")
        ui.setContent {
            WeeklyDealsTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    CoverScreen(
                        query = query, submittedQuery = submittedQuery,
                        onQueryChange = { query = it }, onSearch = { submittedQuery = query },
                        tab = CoverTab.Home, onTabChange = {}, savedIds = emptySet(),
                        onToggleSaved = {}, onOpenAccount = {},
                    )
                }
            }
        }
        ui.onNodeWithTag("grocerySearch").performTextInput("diapers")
        ui.onNodeWithTag("submitSearch").performClick()
        ui.onNodeWithText("Pampers Swaddlers Diapers").assertIsDisplayed()
        ui.onNodeWithText("Sony WH-CH720N Headphones").assertDoesNotExist()
        ui.onNodeWithTag("grocerySearch").performTextClearance()
        ui.onNodeWithTag("grocerySearch").performTextInput("not a deal")
        ui.onNodeWithTag("submitSearch").performClick()
        ui.onNodeWithText("No deals found").assertIsDisplayed()
    }

    private fun screenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.getExternalFilesDir(null), "mockup-review").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
