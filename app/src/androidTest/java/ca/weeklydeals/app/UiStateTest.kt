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
import ca.weeklydeals.app.ui.auth.AuthScreen
import ca.weeklydeals.app.ui.auth.AuthStatus
import ca.weeklydeals.app.ui.auth.AuthUiState
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverStatus
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.cover.CoverUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiStateTest {
    @get:Rule val ui = createComposeRule()

    @Test fun loadingLocksSubmissionButKeepsBackAvailable() {
        ui.setContent {
            WeeklyDealsTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    AuthScreen(
                        mode = AuthMode.Login,
                        onBack = {},
                        onSwitchMode = {},
                        onCreateAccount = { _, _, _ -> },
                        onLogin = { _, _ -> },
                        uiState = AuthUiState(AuthStatus.Loading),
                    )
                }
            }
        }
        ui.onNodeWithTag("authSubmit").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithText("Logging in...").assertIsDisplayed()
        ui.onNodeWithTag("Email address").assertIsNotEnabled()
        ui.onNodeWithTag("Password").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Back to Weekly Deals").assertHasClickAction()
        screenshot("09-login-loading")
    }

    @Test fun immediateFailureWithoutStatusChangeLeavesRetryAvailable() {
        var attempts = 0
        ui.setContent {
            WeeklyDealsTheme {
                AuthScreen(
                    mode = AuthMode.Login, onBack = {}, onSwitchMode = {},
                    onCreateAccount = { _, _, _ -> }, onLogin = { _, _ -> attempts++ },
                    uiState = AuthUiState(AuthStatus.Error, "Please try again."),
                )
            }
        }
        ui.onNodeWithTag("Email address").performTextInput("designer@example.com")
        ui.onNodeWithTag("Password").performTextInput("samplepass")
        ui.onNodeWithTag("authSubmit").performScrollTo().performClick()
        ui.onNodeWithTag("authSubmit").assertIsEnabled().performClick()
        ui.runOnIdle { check(attempts == 2) }
    }

    @Test fun dealErrorRecoveryReturnsToLoadingAndReadyContent() {
        var state by mutableStateOf(CoverUiState(CoverStatus.Error, "Check your connection and try again."))
        ui.setContent {
            WeeklyDealsTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    CoverScreen(
                        query = "", submittedQuery = "", onQueryChange = {}, onSearch = {},
                        tab = CoverTab.Home, onTabChange = {}, savedIds = emptySet(),
                        onToggleSaved = {}, onOpenAccount = {}, uiState = state,
                        onRetry = { state = CoverUiState(CoverStatus.Loading) },
                    )
                }
            }
        }
        ui.onNodeWithTag("coverError").assertIsDisplayed()
        ui.onNodeWithText("Strawberries").assertDoesNotExist()
        screenshot("10-deals-error")
        ui.onNodeWithText("Try again").performClick()
        ui.onNodeWithTag("coverLoading").assertIsDisplayed()
        screenshot("11-deals-loading")
        ui.runOnIdle { state = CoverUiState() }
        ui.onNodeWithTag("coverError").assertDoesNotExist()
        ui.onNodeWithTag("coverLoading").assertDoesNotExist()
        ui.onNodeWithText("Strawberries").assertIsDisplayed()
    }

    private fun screenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.getExternalFilesDir(null), "mockup-review").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
