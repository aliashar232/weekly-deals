package ca.weeklydeals.app.data.remote.dto

/**
 * `supportCases/{id}` (design doc 3.3.3.d). A case holds only its number and status; the
 * link from case to survivor lives in `caseLinks/{id}`, which no app can read, so there is
 * deliberately no client DTO for it.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class SupportCaseDto(
    var caseNumber: String = "",
    var status: String = "",
)
