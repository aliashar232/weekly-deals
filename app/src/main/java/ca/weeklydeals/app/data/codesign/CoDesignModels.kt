package ca.weeklydeals.app.data.codesign

import androidx.annotation.StringRes
import ca.weeklydeals.app.R

/** Feature screens a co-design step can jump to via "Try it" (story #109). */
enum class CoDesignTryTarget {
    DURESS,
    SOS,
    NOTES,
    NEXT_CHAPTER,
    RESOURCES,
}

/** One decision card in the guided advocate review session (story #109). */
data class CoDesignStep(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val contextRes: Int,
    val choiceResList: List<Int>,
    val tryDestination: CoDesignTryTarget? = null,
    @StringRes val notePromptRes: Int = R.string.codesign_note_prompt,
)

/** A single step's saved choice and optional free-text note. */
data class CoDesignAnswer(
    /** Index into [CoDesignStep.choiceResList], [OTHER_CHOICE] for "Something else", or null if skipped. */
    val choiceIndex: Int? = null,
    val note: String = "",
) {
    val isAnswered: Boolean get() = choiceIndex != null || note.isNotBlank()

    fun cleaned(): CoDesignAnswer = copy(note = note.take(MAX_NOTE_LENGTH))

    companion object {
        const val OTHER_CHOICE = -1
        const val MAX_NOTE_LENGTH = 1000
    }
}

/** All answers in a co-design session, keyed by [CoDesignStep.id], plus the active step index. */
data class CoDesignAnswers(
    val entries: Map<String, CoDesignAnswer> = emptyMap(),
    val currentStepIndex: Int = 0,
) {
    fun answerFor(stepId: String): CoDesignAnswer = entries[stepId] ?: CoDesignAnswer()

    fun withChoice(stepId: String, choiceIndex: Int?): CoDesignAnswers {
        val updated = answerFor(stepId).copy(choiceIndex = choiceIndex).cleaned()
        return copy(entries = updateMap(stepId, updated))
    }

    fun withNote(stepId: String, note: String): CoDesignAnswers {
        val updated = answerFor(stepId).copy(note = note).cleaned()
        return copy(entries = updateMap(stepId, updated))
    }

    fun answeredCount(steps: List<CoDesignStep> = CoDesignSteps.all): Int =
        steps.count { answerFor(it.id).isAnswered }

    fun isEmpty(): Boolean = entries.values.none(CoDesignAnswer::isAnswered)

    private fun updateMap(stepId: String, answer: CoDesignAnswer): Map<String, CoDesignAnswer> =
        if (answer.isAnswered) entries + (stepId to answer) else entries - stepId
}

/** The 10 guided co-design review steps for survivor-advocate feedback (story #109). */
object CoDesignSteps {
    val all: List<CoDesignStep> = listOf(
        CoDesignStep(
            id = "disguise",
            titleRes = R.string.codesign_step1_title,
            contextRes = R.string.codesign_step1_context,
            choiceResList = listOf(
                R.string.codesign_step1_choice1,
                R.string.codesign_step1_choice2,
                R.string.codesign_step1_choice3,
                R.string.codesign_step1_choice4,
            ),
            tryDestination = null,
        ),
        CoDesignStep(
            id = "opening",
            titleRes = R.string.codesign_step2_title,
            contextRes = R.string.codesign_step2_context,
            choiceResList = listOf(
                R.string.codesign_step2_choice1,
                R.string.codesign_step2_choice2,
                R.string.codesign_step2_choice3,
            ),
            tryDestination = null,
        ),
        CoDesignStep(
            id = "duress",
            titleRes = R.string.codesign_step3_title,
            contextRes = R.string.codesign_step3_context,
            choiceResList = listOf(
                R.string.codesign_step3_choice1,
                R.string.codesign_step3_choice2,
                R.string.codesign_step3_choice3,
                R.string.codesign_step3_choice4,
            ),
            tryDestination = CoDesignTryTarget.DURESS,
        ),
        CoDesignStep(
            id = "sos",
            titleRes = R.string.codesign_step4_title,
            contextRes = R.string.codesign_step4_context,
            choiceResList = listOf(
                R.string.codesign_step4_choice1,
                R.string.codesign_step4_choice2,
                R.string.codesign_step4_choice3,
                R.string.codesign_step4_choice4,
            ),
            tryDestination = CoDesignTryTarget.SOS,
        ),
        CoDesignStep(
            id = "notes",
            titleRes = R.string.codesign_step5_title,
            contextRes = R.string.codesign_step5_context,
            choiceResList = listOf(
                R.string.codesign_step5_choice1,
                R.string.codesign_step5_choice2,
                R.string.codesign_step5_choice3,
            ),
            tryDestination = CoDesignTryTarget.NOTES,
        ),
        CoDesignStep(
            id = "savings",
            titleRes = R.string.codesign_step6_title,
            contextRes = R.string.codesign_step6_context,
            choiceResList = listOf(
                R.string.codesign_step6_choice1,
                R.string.codesign_step6_choice2,
                R.string.codesign_step6_choice3,
                R.string.codesign_step6_choice4,
            ),
            tryDestination = null,
        ),
        CoDesignStep(
            id = "next_chapter",
            titleRes = R.string.codesign_step7_title,
            contextRes = R.string.codesign_step7_context,
            choiceResList = listOf(
                R.string.codesign_step7_choice1,
                R.string.codesign_step7_choice2,
                R.string.codesign_step7_choice3,
                R.string.codesign_step7_choice4,
            ),
            tryDestination = CoDesignTryTarget.NEXT_CHAPTER,
        ),
        CoDesignStep(
            id = "safe_now",
            titleRes = R.string.codesign_step8_title,
            contextRes = R.string.codesign_step8_context,
            choiceResList = listOf(
                R.string.codesign_step8_choice1,
                R.string.codesign_step8_choice2,
                R.string.codesign_step8_choice3,
            ),
            tryDestination = null,
        ),
        CoDesignStep(
            id = "resources",
            titleRes = R.string.codesign_step9_title,
            contextRes = R.string.codesign_step9_context,
            choiceResList = listOf(
                R.string.codesign_step9_choice1,
                R.string.codesign_step9_choice2,
                R.string.codesign_step9_choice3,
            ),
            tryDestination = CoDesignTryTarget.RESOURCES,
        ),
        CoDesignStep(
            id = "org_share",
            titleRes = R.string.codesign_step10_title,
            contextRes = R.string.codesign_step10_context,
            choiceResList = listOf(
                R.string.codesign_step10_choice1,
                R.string.codesign_step10_choice2,
                R.string.codesign_step10_choice3,
            ),
            tryDestination = null,
            notePromptRes = R.string.codesign_step10_note_prompt,
        ),
    )
}

/**
 * Formats co-design session answers into plain text for the Android share sheet.
 * Only reads [steps] and [answers], never any survivor journal notes or private database records.
 */
object CoDesignSummaryFormatter {
    fun format(
        answers: CoDesignAnswers,
        steps: List<CoDesignStep> = CoDesignSteps.all,
        string: (Int) -> String,
    ): String = buildString {
        appendLine(string(R.string.codesign_share_title))
        appendLine()
        var anyAnswered = false
        steps.forEachIndexed { index, step ->
            val answer = answers.answerFor(step.id)
            if (!answer.isAnswered) return@forEachIndexed
            anyAnswered = true
            appendLine("${index + 1}. ${string(step.titleRes)}")
            val choiceLabel = when (val choice = answer.choiceIndex) {
                null -> null
                CoDesignAnswer.OTHER_CHOICE -> string(R.string.codesign_choice_other)
                in step.choiceResList.indices -> string(step.choiceResList[choice])
                else -> null
            }
            if (choiceLabel != null) {
                appendLine("   ${string(R.string.codesign_summary_choice_prefix)} $choiceLabel")
            }
            val note = answer.note.trim()
            if (note.isNotEmpty()) {
                appendLine("   ${string(R.string.codesign_summary_note_prefix)} $note")
            }
            appendLine()
        }
        if (!anyAnswered) {
            appendLine(string(R.string.codesign_summary_empty))
        }
    }.trimEnd()
}
