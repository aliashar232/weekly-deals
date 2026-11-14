package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Staged onboarding progress (#56, design doc 2.7.2), one row with id "me". The answers live in
 * the profile and contacts tables; this keeps only where the survivor stopped and the document
 * ticks and notes, so setup can resume at the same step after Quick Exit.
 */
@Entity(tableName = "onboarding")
data class OnboardingEntity(
    @PrimaryKey val id: String = "me",
    /** The step to show next: 0 situation, 1 documents, 2 contacts, 3 done. */
    val step: Int = 0,
    val finished: Boolean = false,
    /** "Save for later": setup stays closed until resumed from the home screen card. */
    val savedForLater: Boolean = false,
    /** Keys from `OnboardingDocuments` the survivor ticked. */
    val checkedDocuments: Set<String> = emptySet(),
    val documentNotes: String = "",
)
