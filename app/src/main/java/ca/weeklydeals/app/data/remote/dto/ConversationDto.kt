package ca.weeklydeals.app.data.remote.dto

/**
 * `conversations/{id}` (design doc 3.3.3.d). Only the listed members can read the
 * conversation and its `messages` subcollection.
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class ConversationDto(
    /** Firebase uids of the members. */
    var members: List<String> = emptyList(),
)
