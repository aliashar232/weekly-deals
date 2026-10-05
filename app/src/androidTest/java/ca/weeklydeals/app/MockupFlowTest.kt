package ca.weeklydeals.app

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Rule
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MockupFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Before fun waitForDemoDeals() {
        ui.waitUntil(5_000) {
            ui.onAllNodesWithText("Strawberries").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun searchRejectsWrongPinAndExitClearsPrivateNavigation() {
        screenshot("01-cover")
        search("milk")
        ui.onNodeWithText("Whole Milk").assertIsDisplayed()
        ui.onNodeWithText("Strawberries").assertDoesNotExist()
        search("#111111")
        ui.onNodeWithText("No deals found").assertIsDisplayed()
        ui.onNodeWithText("Your space").assertDoesNotExist()
        search("#482913")
        ui.onNodeWithText("Your space").assertIsDisplayed()
        ui.onNodeWithText("Support").assertIsDisplayed()
        screenshot("04-dashboard")
        ui.onNodeWithText("Quick Exit").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        assertEmptyInput("grocerySearch")
        ui.onNodeWithText("Your space").assertDoesNotExist()
        ui.activityRule.scenario.onActivity { activity ->
            check(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
        }
    }

    @Test fun accountFormsValidateAndUseTheNewSessionPin() {
        ui.onNodeWithText("Login / Sign up").performClick()
        screenshot("02-create-account")
        ui.onNodeWithText("Sign in").performScrollTo().performClick()
        ui.onNodeWithText("Welcome back").assertIsDisplayed()
        screenshot("03-login")
        ui.onNodeWithText("Forgot password?").performClick()
        ui.onNodeWithText("Password reset is not connected in this UI prototype. No reset email has been sent.")
            .assertIsDisplayed()
        ui.onNodeWithText("OK").performClick()
        ui.onNodeWithText("Create account").performScrollTo().performClick()
        ui.onNodeWithTag("Email address").performTextInput("designer@example.com")
        ui.onNodeWithTag("Password").performTextInput("samplepass")
        ui.onNodeWithTag("Confirm password").performTextInput("different")
        ui.onNodeWithTag("Privacy PIN").performScrollTo().performTextInput("123456")
        ui.onNodeWithTag("Confirm PIN").performScrollTo().performTextInput("123456")
        ui.onAllNodesWithText("Create account").filter(hasClickAction()).onFirst().performScrollTo().performClick()
        ui.onNodeWithText("Passwords must match.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("Confirm password").performScrollTo().performTextReplacement("samplepass")
        ui.onAllNodesWithText("Create account").filter(hasClickAction()).onFirst().performScrollTo().performClick()
        waitForTag("authSuccess")
        ui.onNodeWithText("Account created").assertIsDisplayed()
        screenshot("05-account-success")
        ui.onNodeWithTag("authContinue").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        search("#123456")
        ui.onNodeWithText("Your space").assertIsDisplayed()
    }

    @Test fun savedDealsAndSettingsNavigationRespondToChanges() {
        ui.onNodeWithText("Cart").assertDoesNotExist()
        ui.onNodeWithContentDescription("Add Strawberries to shopping list").assertDoesNotExist()
        ui.onNodeWithTag("coverTabSaved").performClick()
        ui.onNodeWithText("No saved deals yet").assertIsDisplayed()
        screenshot("06-saved-empty")
        ui.onNodeWithText("Browse deals").performClick()
        ui.onNodeWithContentDescription("Save Strawberries").performClick()
        ui.onNodeWithText("Saved").performClick()
        ui.onNodeWithText("Strawberries").assertIsDisplayed()
        ui.onNodeWithText("Whole Milk").assertDoesNotExist()
        ui.onNodeWithTag("coverTabSettings").performClick()
        ui.onNodeWithText("Version 0.1").assertIsDisplayed()
        ui.onNodeWithTag("grocerySearch").assertDoesNotExist()
        ui.onNodeWithTag("coverTabHome").performClick()
        ui.onNodeWithText("Whole Milk").assertIsDisplayed()
    }

    @Test fun emptySearchAndWrongPromoAttemptRecoverWithoutShowingCode() {
        search("kiwi")
        ui.onNodeWithText("No deals found").assertIsDisplayed()
        ui.onNodeWithText("Clear search").performClick()
        ui.onNodeWithText("Strawberries").assertIsDisplayed()

        search("#111111")
        ui.onNodeWithText("No deals found").assertIsDisplayed()
        assertEmptyInput("grocerySearch")
        ui.onNodeWithText("111111").assertDoesNotExist()
        ui.onNodeWithText("Clear search").performClick()
        ui.onNodeWithText("Whole Milk").assertIsDisplayed()
    }

    @Test fun everyDashboardDestinationKeepsQuickExitAvailable() {
        search("#482913")
        ui.onNodeWithTag("quickExitButton").assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        listOf(
            "Trusted contacts",
            "Share location",
            "Messages",
            "AI assistant",
            "Documents",
            "Notes & incidents",
            "Resources",
            "Support",
        ).forEach { destination ->
            ui.onNodeWithText(destination).performClick()
            ui.onNodeWithText("Feature preview").assertIsDisplayed()
            ui.onNodeWithTag("quickExitButton").assertHeightIsAtLeast(48.dp)
            ui.onNodeWithTag("dashboardBackHome").performClick()
        }

        ui.onNodeWithTag("dashboardTabUpdates").performClick()
        ui.onNodeWithText("Feature preview").assertIsDisplayed()
        ui.onNodeWithTag("quickExitButton").assertHeightIsAtLeast(48.dp)
        ui.onNodeWithTag("dashboardTabSettings").performClick()
        ui.onNodeWithTag("quickExitButton").performClick()
        ui.onNodeWithTag("grocerySearch").assertIsDisplayed()
    }

    @Test fun loginErrorKeepsInputsAndSuccessWaitsForContinue() {
        openLogin()
        ui.onNodeWithTag("Email address").performTextInput("offline@example.com")
        ui.onNodeWithTag("Password").performTextInput("samplepass")
        ui.onNodeWithTag("authSubmit").performScrollTo().performClick()
        waitForTag("authError")
        ui.onNodeWithTag("authError").performScrollTo()
        ui.onNodeWithText("We couldn't connect. Please try again.").assertIsDisplayed()
        ui.onNodeWithTag("Email address").assertTextEquals("offline@example.com")
        screenshot("07-login-error")
        ui.onNodeWithTag("Email address").performTextReplacement("designer@example.com")
        ui.onNodeWithTag("authError").assertDoesNotExist()
        ui.onNodeWithTag("authSubmit").performScrollTo().performClick()
        waitForTag("authSuccess")
        ui.onNodeWithText("Logged in").assertIsDisplayed()
        ui.onNodeWithTag("grocerySearch").assertDoesNotExist()
        screenshot("08-login-success")
        ui.onNodeWithTag("authContinue").performClick()
        ui.onNodeWithTag("grocerySearch").assertIsDisplayed()
    }

    @Test fun backDuringSubmissionCancelsItsResult() {
        openLogin()
        ui.onNodeWithTag("Email address").performTextInput("designer@example.com")
        ui.onNodeWithTag("Password").performTextInput("samplepass")
        ui.onNodeWithTag("authSubmit").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Back to Weekly Deals").performClick()
        ui.onNodeWithTag("grocerySearch").assertIsDisplayed()
        ui.waitUntil(5_000) {
            ui.onAllNodesWithText("Strawberries").fetchSemanticsNodes().isNotEmpty()
        }
        // Reopen the form after the old callback could have finished; it must be a fresh form.
        Thread.sleep(1_100)
        openLogin()
        ui.onNodeWithTag("authSuccess").assertDoesNotExist()
        assertEmptyInput("Email address")
    }

    private fun openLogin() {
        ui.onNodeWithText("Login / Sign up").performClick()
        ui.onNodeWithText("Sign in").performScrollTo().performClick()
    }

    private fun waitForTag(tag: String) {
        ui.waitUntil(5_000) {
            ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertEmptyInput(tag: String) {
        ui.onNodeWithTag(tag).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")),
        )
    }

    private fun search(value: String) {
        ui.onNodeWithTag("grocerySearch").performTextReplacement(value)
        ui.onNodeWithTag("submitSearch").performClick()
    }

    private fun screenshot(name: String) {
        // Only this test temporarily clears screen capture protection for mockup review images.
        var protectedBefore = false
        ui.activityRule.scenario.onActivity {
            protectedBefore = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        ui.waitForIdle()
        val folder = File(ui.activity.getExternalFilesDir(null), "mockup-review").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        ui.activityRule.scenario.onActivity {
            if (protectedBefore) it.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
