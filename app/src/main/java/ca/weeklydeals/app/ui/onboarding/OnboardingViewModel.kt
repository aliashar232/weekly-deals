package ca.weeklydeals.app.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.onboarding.OnboardingProgress
import ca.weeklydeals.app.data.onboarding.OnboardingRepository
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.ui.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The setup steps (56.1), in order. Their positions are what the database stores. */
enum class OnboardingStep { Situation, Documents, Contacts, Done }

enum class OnboardingPhase {
    /** Reading the saved progress. */
    Loading,

    /** Guided setup is on screen. */
    Setup,

    /** "Save for later": the dashboard shows a card to continue. */
    SavedForLater,

    /** Finished, or an account that already had answers: the dashboard as usual. */
    Finished,

    /** Progress could not be read: never block the survivor, show the dashboard. */
    Unavailable,
}

data class OnboardingUiState(
    val phase: OnboardingPhase = OnboardingPhase.Loading,
    val step: OnboardingStep = OnboardingStep.Situation,
    val situation: String = "",
    val checkedDocuments: Set<String> = emptySet(),
    val documentNotes: String = "",
    val contactNames: List<String> = emptyList(),
    val contactName: String = "",
    val contactPhone: String = "",
    val contactRelationship: String = "",
    val contactError: UiText? = null,
    val addingContact: Boolean = false,
    val message: UiText? = null,
) {
    /** 1-based number of the question steps (Done is not counted). */
    val stepNumber: Int get() = (step.ordinal + 1).coerceAtMost(QUESTION_STEPS)
    val canAddContact: Boolean get() = contactNames.size < MAX_SETUP_CONTACTS

    companion object {
        const val QUESTION_STEPS = 3

        /** Setup asks for the first few; more can be added later under Trusted contacts. */
        const val MAX_SETUP_CONTACTS = 3
    }
}

/**
 * Staged onboarding (#56, design doc 2.7.2): a short guided setup that can be finished in stages,
 * because a survivor may only have a few safe minutes. Typing is saved about a second after it
 * stops, and every step change is saved, so after Quick Exit the next unlock resumes at the same
 * step (56.2). Everything stays in the encrypted database (56.3). Never logs the answers.
 */
class OnboardingViewModel(
    private val repository: OnboardingRepository,
    private val autosaveDelayMillis: Long = AUTOSAVE_DELAY_MS,
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    private var progress = OnboardingProgress()
    private var situationSave: Job? = null
    private var documentsSave: Job? = null

    init {
        viewModelScope.launch {
            val loaded = attempt { repository.load() }
            if (loaded == null) {
                _state.update { it.copy(phase = OnboardingPhase.Unavailable) }
                return@launch
            }
            progress = loaded
            val names = attempt { repository.contactNames() }.orEmpty()
            _state.update {
                it.copy(
                    phase = when {
                        loaded.finished -> OnboardingPhase.Finished
                        loaded.savedForLater -> OnboardingPhase.SavedForLater
                        else -> OnboardingPhase.Setup
                    },
                    step = OnboardingStep.entries[loaded.step.coerceIn(0, OnboardingStep.entries.lastIndex)],
                    situation = loaded.situationSummary,
                    checkedDocuments = loaded.checkedDocuments,
                    documentNotes = loaded.documentNotes,
                    contactNames = names,
                )
            }
        }
    }

    fun onSituationChanged(text: String) {
        val value = text.take(MAX_TEXT)
        _state.update { it.copy(situation = value) }
        situationSave?.cancel()
        situationSave = viewModelScope.launch {
            delay(autosaveDelayMillis)
            saveSituationNow()
        }
    }

    fun onDocumentToggled(key: String) {
        _state.update {
            val checked = if (key in it.checkedDocuments) it.checkedDocuments - key else it.checkedDocuments + key
            it.copy(checkedDocuments = checked)
        }
        documentsSave?.cancel()
        documentsSave = viewModelScope.launch { saveDocumentsNow() }
    }

    fun onDocumentNotesChanged(text: String) {
        _state.update { it.copy(documentNotes = text.take(MAX_TEXT)) }
        documentsSave?.cancel()
        documentsSave = viewModelScope.launch {
            delay(autosaveDelayMillis)
            saveDocumentsNow()
        }
    }

    fun onContactNameChanged(text: String) = _state.update { it.copy(contactName = text.take(MAX_FIELD), contactError = null) }

    fun onContactPhoneChanged(text: String) = _state.update { it.copy(contactPhone = text.take(MAX_FIELD), contactError = null) }

    fun onContactRelationshipChanged(text: String) =
        _state.update { it.copy(contactRelationship = text.take(MAX_FIELD), contactError = null) }

    fun onAddContact() {
        val current = _state.value
        if (current.addingContact || !current.canAddContact) return
        val error = when {
            current.contactName.isBlank() -> MSG_NAME_NEEDED
            !ContactRepository.validPhone(current.contactPhone) -> MSG_PHONE_INVALID
            current.contactRelationship.isBlank() -> MSG_RELATIONSHIP_NEEDED
            else -> null
        }
        if (error != null) {
            _state.update { it.copy(contactError = error) }
            return
        }
        _state.update { it.copy(addingContact = true, contactError = null) }
        viewModelScope.launch {
            val added = attempt {
                repository.addContact(current.contactName, current.contactPhone, current.contactRelationship)
                true
            } ?: false
            val names = if (added) attempt { repository.contactNames() } else null
            _state.update {
                if (added) {
                    it.copy(
                        addingContact = false,
                        contactNames = names ?: (it.contactNames + current.contactName.trim()),
                        contactName = "",
                        contactPhone = "",
                        contactRelationship = "",
                    )
                } else {
                    it.copy(addingContact = false, contactError = MSG_CONTACT_NOT_SAVED)
                }
            }
        }
    }

    /** Saves this step's answers and moves on. */
    fun onNext() {
        viewModelScope.launch {
            flush()
            moveTo(_state.value.step.ordinal + 1)
        }
    }

    /** Moves on and drops whatever was typed on this step but not saved yet. */
    fun onSkip() {
        situationSave?.cancel()
        documentsSave?.cancel()
        viewModelScope.launch { moveTo(_state.value.step.ordinal + 1) }
    }

    fun onBack() {
        val step = _state.value.step
        if (step == OnboardingStep.Situation) return
        viewModelScope.launch {
            flush()
            moveTo(step.ordinal - 1)
        }
    }

    /** Saves what was typed and closes setup until it is resumed from the home screen. */
    fun onSaveForLater() {
        viewModelScope.launch {
            flush()
            persist(progress.copy(step = _state.value.step.ordinal, savedForLater = true))
            _state.update { it.copy(phase = OnboardingPhase.SavedForLater) }
        }
    }

    /** "Continue setup" on the home screen card. */
    fun onResume() {
        viewModelScope.launch {
            persist(progress.copy(savedForLater = false))
            _state.update { it.copy(phase = OnboardingPhase.Setup, message = null) }
        }
    }

    /** "Open your space" on the last step. */
    fun onFinish() {
        viewModelScope.launch {
            flush()
            persist(progress.copy(step = OnboardingStep.Done.ordinal, finished = true, savedForLater = false))
            _state.update { it.copy(phase = OnboardingPhase.Finished) }
        }
    }

    fun onMessageShown() = _state.update { it.copy(message = null) }

    private suspend fun moveTo(index: Int) {
        val step = OnboardingStep.entries[index.coerceIn(0, OnboardingStep.entries.lastIndex)]
        _state.update { it.copy(step = step, contactError = null) }
        persist(progress.copy(step = step.ordinal))
    }

    private suspend fun persist(next: OnboardingProgress) {
        progress = next
        if (attempt { repository.saveProgress(next) } == null) {
            _state.update { it.copy(message = MSG_NOT_SAVED) }
        }
    }

    /** Writes any answer still waiting for its autosave. */
    private suspend fun flush() {
        if (situationSave?.isActive == true) {
            situationSave?.cancel()
            saveSituationNow()
        }
        if (documentsSave?.isActive == true) {
            documentsSave?.cancel()
            saveDocumentsNow()
        }
    }

    private suspend fun saveSituationNow() {
        val text = _state.value.situation
        if (attempt { repository.saveSituation(text) } == null) _state.update { it.copy(message = MSG_NOT_SAVED) }
    }

    private suspend fun saveDocumentsNow() {
        val current = _state.value
        if (attempt { repository.saveDocuments(current.checkedDocuments, current.documentNotes) } == null) {
            _state.update { it.copy(message = MSG_NOT_SAVED) }
        }
    }

    // The database closes when the app locks (Quick Exit); a save then just fails quietly.
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        const val AUTOSAVE_DELAY_MS = 1_000L
        const val MAX_TEXT = 4_000
        const val MAX_FIELD = 100

        val MSG_NAME_NEEDED = UiText.Resource(R.string.onboarding_contact_name_needed)
        val MSG_PHONE_INVALID = UiText.Resource(R.string.onboarding_contact_phone_invalid)
        val MSG_RELATIONSHIP_NEEDED = UiText.Resource(R.string.onboarding_contact_relationship_needed)
        val MSG_CONTACT_NOT_SAVED = UiText.Resource(R.string.onboarding_contact_not_saved)
        val MSG_NOT_SAVED = UiText.Resource(R.string.onboarding_not_saved)
    }
}
