package ca.weeklydeals.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.onboarding.OnboardingRepository

/**
 * Sits in front of the survivor's dashboard (#56): shows guided setup until it is finished or
 * saved for later, then the dashboard, with a "Finish setting up" card for [dashboard] to place
 * on the home screen while setup is saved for later. Without a repository (locked) or when the
 * progress cannot be read, the dashboard shows as usual: setup never blocks the survivor.
 */
@Composable
fun OnboardingHost(
    repository: OnboardingRepository?,
    onQuickExit: () -> Unit,
    dashboard: @Composable (resumeCard: (@Composable () -> Unit)?) -> Unit,
) {
    if (repository == null) {
        dashboard(null)
        return
    }
    // A new unlock builds a new repository on a new database, so key on its identity.
    val viewModel: OnboardingViewModel = viewModel(key = "onboarding:" + System.identityHashCode(repository)) {
        OnboardingViewModel(repository)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state.phase) {
        // A short read of one row: a blank screen, so the dashboard never flashes first.
        OnboardingPhase.Loading -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        OnboardingPhase.Setup -> OnboardingScreen(
            state = state,
            actions = OnboardingActions(
                onSituationChanged = viewModel::onSituationChanged,
                onDocumentToggled = viewModel::onDocumentToggled,
                onDocumentNotesChanged = viewModel::onDocumentNotesChanged,
                onContactNameChanged = viewModel::onContactNameChanged,
                onContactPhoneChanged = viewModel::onContactPhoneChanged,
                onContactRelationshipChanged = viewModel::onContactRelationshipChanged,
                onAddContact = viewModel::onAddContact,
                onNext = viewModel::onNext,
                onSkip = viewModel::onSkip,
                onBack = viewModel::onBack,
                onSaveForLater = viewModel::onSaveForLater,
                onFinish = viewModel::onFinish,
                onQuickExit = onQuickExit,
            ),
        )
        OnboardingPhase.SavedForLater -> dashboard { OnboardingResumeCard(state, onContinue = viewModel::onResume) }
        OnboardingPhase.Finished, OnboardingPhase.Unavailable -> dashboard(null)
    }
}
