package ca.weeklydeals.app

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MockupFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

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
        // Only the typed text: the field's Text also carries the "Search groceries..." placeholder.
        ui.onNodeWithTag("grocerySearch")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        ui.onNodeWithText("Your space").assertDoesNotExist()
        ui.activityRule.scenario.onActivity { activity ->
            check(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
        }
    }

    // Checks the forms only: submitting reaches the backend, which device tests don't start.
    @Test fun accountFormsValidateBeforeSubmitting() {
        ui.onNodeWithText("Login / Sign up").performClick()
        screenshot("02-create-account")
        // The cover app must not hint that a hidden space exists.
        ui.onNodeWithText("search bar", substring = true, ignoreCase = true).assertDoesNotExist()
        ui.onNodeWithText("Sign in").performScrollTo().performClick()
        ui.onNodeWithText("Welcome back").assertIsDisplayed()
        screenshot("03-login")
        ui.onNodeWithText("Create account").performScrollTo().performClick()
        ui.onNodeWithTag("Email address").performTextInput("designer@example.test")
        ui.onNodeWithTag("Password").performTextInput("short")
        ui.onNodeWithTag("Confirm password").performTextInput("different")
        ui.onNodeWithTag("Privacy PIN").performScrollTo().performTextInput("12345")
        ui.onNodeWithTag("Confirm PIN").performScrollTo().performTextInput("12345")
        ui.onAllNodesWithText("Create account").filter(hasClickAction()).onFirst().performScrollTo().performClick()
        ui.onNodeWithText("Use at least 8 characters.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Passwords must match.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Enter a six-digit PIN.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("authBusy").assertDoesNotExist()
    }

    @Test fun savedDealsAndSettingsNavigationRespondToChanges() {
        ui.onNodeWithText("Cart").assertDoesNotExist()
        ui.onNodeWithContentDescription("Add Strawberries to shopping list").assertDoesNotExist()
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

    private fun search(value: String) {
        ui.onNodeWithTag("grocerySearch").performTextReplacement(value)
        ui.onNodeWithTag("submitSearch").performClick()
    }

    private fun screenshot(name: String) {
        // Only this test temporarily clears screen capture protection for mockup review images.
        ui.activityRule.scenario.onActivity { it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        ui.waitForIdle()
        val folder = File(ui.activity.getExternalFilesDir(null), "mockup-review").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        ui.activityRule.scenario.onActivity {
            if (name != "01-cover") it.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
