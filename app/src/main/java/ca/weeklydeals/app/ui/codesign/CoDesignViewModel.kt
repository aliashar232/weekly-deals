package ca.weeklydeals.app.ui.codesign

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.weeklydeals.app.data.codesign.CoDesignAnswers
import ca.weeklydeals.app.data.codesign.CoDesignSessionStore
import ca.weeklydeals.app.data.codesign.CoDesignStep
import ca.weeklydeals.app.data.codesign.CoDesignSteps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CoDesignUiState(
    val steps: List<CoDesignStep> = CoDesignSteps.all,
    val stepIndex: Int = 0,
    val answers: CoDesignAnswers = CoDesignAnswers(),
    val showSummary: Boolean = false,
    val loaded: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val currentStep: CoDesignStep get() = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val isFirstStep: Boolean get() = stepIndex <= 0
    val isLastStep: Boolean get() = stepIndex >= steps.lastIndex
}

/**
 * Drives the guided co-design review session (story #109).
 * Loads saved encrypted answers on start and autosaves every change so a session can be paused.
 */
class CoDesignViewModel(
    private val store: CoDesignSessionStore,
    private val steps: List<CoDesignStep> = CoDesignSteps.all,
) : ViewModel() {

    private val _state = MutableStateFlow(CoDesignUiState(steps = steps))
    val state: StateFlow<CoDesignUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val saved = try {
                store.load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                CoDesignAnswers()
            }
            val clamped = saved.currentStepIndex.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
            _state.update {
                it.copy(
                    stepIndex = clamped,
                    answers = saved.copy(currentStepIndex = clamped),
                    loaded = true,
                    saveFailed = false,
                )
            }
        }
    }

    fun selectChoice(stepId: String, choiceIndex: Int) {
        updateAnswers { current ->
            val existing = current.answerFor(stepId).choiceIndex
            val nextChoice = if (existing == choiceIndex) null else choiceIndex
            current.withChoice(stepId, nextChoice)
        }
    }

    fun updateNote(stepId: String, note: String) {
        updateAnswers { current -> current.withNote(stepId, note) }
    }

    fun next() {
        val current = _state.value
        if (current.isLastStep) {
            _state.update { it.copy(showSummary = true) }
        } else {
            goToStep(current.stepIndex + 1)
        }
    }

    fun skip() {
        next()
    }

    fun back() {
        val current = _state.value
        if (current.showSummary) {
            _state.update { it.copy(showSummary = false) }
        } else if (!current.isFirstStep) {
            goToStep(current.stepIndex - 1)
        }
    }

    fun openSummary() {
        _state.update { it.copy(showSummary = true) }
    }

    fun jumpToStep(index: Int) {
        val clamped = index.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
        _state.update { it.copy(showSummary = false) }
        goToStep(clamped)
    }

    fun clearSession() {
        val empty = CoDesignAnswers(currentStepIndex = 0)
        _state.update {
            it.copy(
                stepIndex = 0,
                answers = empty,
                showSummary = false,
                saveFailed = false,
            )
        }
        viewModelScope.launch {
            try {
                store.clear()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(saveFailed = true) }
            }
        }
    }

    private fun goToStep(index: Int) {
        val clamped = index.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
        val updated = _state.value.answers.copy(currentStepIndex = clamped)
        _state.update { it.copy(stepIndex = clamped, answers = updated, saveFailed = false) }
        persist(updated)
    }

    private fun updateAnswers(transform: (CoDesignAnswers) -> CoDesignAnswers) {
        var nextAnswers: CoDesignAnswers? = null
        _state.update { current ->
            val updated = transform(current.answers).copy(currentStepIndex = current.stepIndex)
            nextAnswers = updated
            current.copy(answers = updated, saveFailed = false)
        }
        nextAnswers?.let(::persist)
    }

    private fun persist(answers: CoDesignAnswers) {
        viewModelScope.launch {
            try {
                store.save(answers)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(saveFailed = true) }
            }
        }
    }
}
