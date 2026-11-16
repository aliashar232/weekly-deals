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
import ca.weeklydeals.app.data.crypto.KeyManager
import ca.weeklydeals.app.data.crypto.PasscodeGate
import ca.weeklydeals.app.data.local.DealsDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MockupFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    // setUpPin() never overwrites an existing PIN, so a rerun on a dirty install would keep the
    // first run's database. Clearing here keeps each run hermetic without teaching production
    // code to delete a survivor's data.
    @Before fun clearPrivateStore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(DealsDatabase.FILE_NAME)
        File(context.noBackupFilesDir, KeyManager.GATE_FILE_NAME).delete()
        File(context.noBackupFilesDir, PasscodeGate.STATE_FILE_NAME).delete()
        File(context.filesDir, "docs").deleteRecursively()
        // Firebase Auth survives app restarts separately from the private database. Start each
        // form-flow test signed out so the cover exposes the same account entry point every run.
        ui.activityRule.scenario.onActivity { activity ->
            (activity.application as WeeklyDealsApplication).container.authManager.signOut()
        }
        ui.waitUntil(5_000) {
            ui.onAllNodesWithText("Login / Sign up").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun searchRejectsWrongPinAndExitClearsPrivateNavigation() {
        screenshot("01-cover")
        search("milk")
        ui.onNodeWithText("Whole Milk").assertIsDisplayed()
        ui.onNodeWithText("Strawberries").assertDoesNotExist()
        search("#111111")
        // The gate decides off the main thread, which Compose's idle check does not track.
        ui.waitUntil(GATE_TIMEOUT_MS) { ui.onAllNodesWithText("No deals found").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("No deals found").assertIsDisplayed()
        ui.onNodeWithText("Your space").assertDoesNotExist()
        // There is no account in a device test, so the Privacy PIN is created here directly.
        ui.activityRule.scenario.onActivity { activity ->
            val container = (activity.application as WeeklyDealsApplication).container
            container.setUpPin("482913")
        }
        search("#482913")
        skipSetup()
        ui.waitUntil(GATE_TIMEOUT_MS) { ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Your space").assertIsDisplayed()
        // More tiles than fit on one screen since Medical Info and Safety Plan (#38, #41).
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Support"))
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

    @Test fun securityIncidentSurvivesQuickExitAndUnlock() {
        ui.activityRule.scenario.onActivity { activity ->
            (activity.application as WeeklyDealsApplication).container.setUpPin("482913")
        }
        search("#482913")
        skipSetup()
        ui.waitUntil(60_000) { ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isNotEmpty() }
        // The tile list is lazy, so scroll it until the tile exists (#38/#41 added tiles above it).
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Notes & incidents"))
        ui.onNodeWithText("Notes & incidents").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("notesLoading").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("newIncidentReport").performScrollTo().performClick()
        ui.onNodeWithTag("journalTitle").performTextInput("Demo security event")
        ui.onNodeWithTag("journalBody").performTextInput("Fictional incident recorded for story 26.")
        ui.onNodeWithTag("saveJournalEntry").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("journalBody").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText("Demo security event").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Quick Exit").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        ui.activityRule.scenario.onActivity { activity ->
            check((activity.application as WeeklyDealsApplication).container.database == null)
        }
        search("#482913")
        ui.waitUntil(60_000) { ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isNotEmpty() }
        // The tile list is lazy, so scroll it until the tile exists (#38/#41 added tiles above it).
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Notes & incidents"))
        ui.onNodeWithText("Notes & incidents").performClick()
        ui.onNodeWithTag("journalFilterIncidents").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Demo security event").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Demo security event").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("journalFilterNotes").performScrollTo().performClick()
        ui.onNodeWithText("Demo security event").assertDoesNotExist()
    }
    /** The 56 demo: two setup steps, Quick Exit, unlock, resume at step three, answers on the profile. */
    @Test fun setupResumesAfterQuickExitAndTheAnswersShowOnTheProfile() {
        ui.activityRule.scenario.onActivity { activity ->
            (activity.application as WeeklyDealsApplication).container.setUpPin("482913")
        }
        search("#482913")
        waitForStep(1)
        ui.onNodeWithTag("onboardingSituation").performTextInput("Fictional situation for story 56")
        ui.onNodeWithTag("onboardingNext").performClick()
        waitForStep(2)
        ui.onNodeWithTag("onboardingDoc-id").performScrollTo().performClick()
        ui.onNodeWithTag("onboardingNext").performClick()
        waitForStep(3)

        ui.onNodeWithText("Quick Exit").performClick()
        ui.onNodeWithText("Weekly Deals").assertIsDisplayed()
        search("#482913")

        waitForStep(3)
        ui.onNodeWithTag("onboardingContactName").performTextInput("Sam Rivera")
        ui.onNodeWithTag("onboardingContactPhone").performTextInput("780-555-0142")
        ui.onNodeWithTag("onboardingContactRelationship").performTextInput("Friend")
        ui.onNodeWithTag("onboardingAddContact").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("onboardingContactSaved").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("onboardingNext").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("onboardingFinish").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("onboardingFinish").performClick()

        ui.waitUntil(5_000) { ui.onAllNodesWithText("Your space").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dashboardFeatures").performScrollToNode(hasText("Your information"))
        ui.onNodeWithText("Your information").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Fictional situation for story 56", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("ID or passport", substring = true).onFirst().assertExists()
    }

    /** A brand-new account sees guided setup first (#56); skip through it to reach the dashboard. */
    private fun skipSetup() {
        for (step in 1..3) {
            waitForStep(step)
            ui.onNodeWithTag("onboardingSkip").performClick()
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("onboardingFinish").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("onboardingFinish").performClick()
    }

    private fun waitForStep(step: Int) {
        ui.waitUntil(GATE_TIMEOUT_MS) { ui.onAllNodesWithText("Step $step of 3").fetchSemanticsNodes().isNotEmpty() }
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

    private companion object {
        /** PBKDF2 with 600 000 rounds can take a few seconds on an emulator. */
        const val GATE_TIMEOUT_MS = 15_000L
    }
}
