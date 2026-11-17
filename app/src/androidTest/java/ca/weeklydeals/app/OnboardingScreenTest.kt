package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.ui.onboarding.OnboardingActions
import ca.weeklydeals.app.ui.onboarding.OnboardingResumeCard
import ca.weeklydeals.app.ui.onboarding.OnboardingScreen
import ca.weeklydeals.app.ui.onboarding.OnboardingStep
import ca.weeklydeals.app.ui.onboarding.OnboardingUiState
import ca.weeklydeals.app.ui.onboarding.OnboardingPhase
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Backlog 56.2: one screen per step with Skip, Save for later and Quick Exit; a card to resume. */
@RunWith(AndroidJUnit4::class)
class OnboardingScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(state: OnboardingUiState, events: MutableList<String>) {
        compose.setContent {
            WeeklyDealsTheme {
                OnboardingScreen(
                    state = state,
                    actions = OnboardingActions(
                        onNext = { events += "next" },
                        onSkip = { events += "skip" },
                        onSaveForLater = { events += "later" },
                        onQuickExit = { events += "exit" },
                        onDocumentToggled = { events += "doc:$it" },
                        onFinish = { events += "finish" },
                    ),
                )
            }
        }
    }

    @Test
    fun everyStepOffersNextSkipSaveForLaterAndQuickExit() {
        val events = mutableListOf<String>()
        show(OnboardingUiState(phase = OnboardingPhase.Setup), events)

        compose.onNodeWithText("Step 1 of 3").assertIsDisplayed()
        compose.onNodeWithTag("onboardingNext").performClick()
        compose.onNodeWithTag("onboardingSkip").performClick()
        compose.onNodeWithTag("onboardingSaveForLater").performClick()
        compose.onNodeWithTag("quickExitButton").performClick()

        compose.runOnIdle { assertEquals(listOf("next", "skip", "later", "exit"), events) }
    }

    @Test
    fun theDocumentsStepShowsTicks() {
        val events = mutableListOf<String>()
        show(OnboardingUiState(phase = OnboardingPhase.Setup, step = OnboardingStep.Documents, checkedDocuments = setOf("id")), events)

        compose.onNodeWithText("Step 2 of 3").assertIsDisplayed()
        compose.onNodeWithTag("onboardingDoc-id").performScrollTo().assertIsOn()
        compose.onNodeWithTag("onboardingDoc-lease").performScrollTo().performClick()

        compose.runOnIdle { assertEquals(listOf("doc:lease"), events) }
    }

    @Test
    fun aFullContactListPointsToTrustedContacts() {
        show(
            OnboardingUiState(phase = OnboardingPhase.Setup, step = OnboardingStep.Contacts, contactNames = listOf("A Test", "B Test", "C Test")),
            mutableListOf(),
        )

        compose.onNodeWithTag("onboardingContactName").assertDoesNotExist()
        compose.onNodeWithText("That's three for now. Add more later under Trusted contacts.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theLastStepOpensTheSpace() {
        val events = mutableListOf<String>()
        show(OnboardingUiState(phase = OnboardingPhase.Setup, step = OnboardingStep.Done), events)

        compose.onNodeWithTag("onboardingDone").assertIsDisplayed()
        compose.onNodeWithTag("onboardingFinish").performClick()

        compose.runOnIdle { assertEquals(listOf("finish"), events) }
    }

    @Test
    fun theResumeCardShowsTheStepAndContinues() {
        var continued = false
        compose.setContent {
            WeeklyDealsTheme {
                OnboardingResumeCard(OnboardingUiState(step = OnboardingStep.Contacts), onContinue = { continued = true })
            }
        }

        compose.onNodeWithText("Finish setting up").assertIsDisplayed()
        compose.onNodeWithText("Step 3 of 3").assertIsDisplayed()
        compose.onNodeWithTag("onboardingContinue").performClick()

        compose.runOnIdle { assertEquals(true, continued) }
    }
}
