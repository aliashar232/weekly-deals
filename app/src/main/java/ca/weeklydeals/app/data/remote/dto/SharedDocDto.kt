package ca.weeklydeals.app.data.remote.dto

/**
 * `sharedDocs/{id}` (design doc 3.3.3.d): metadata for a document the survivor shared.
 * The file itself is Tink-encrypted on the phone and uploaded to Cloud Storage at
 * [storagePath] (`shared/{ownerUid}/{docId}.bin`). Readable by the owner and [allowedUids].
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
data class SharedDocDto(
    var ownerUid: String = "",
    var allowedUids: List<String> = emptyList(),
    var storagePath: String = "",
    /** A local `DocCategory` name, e.g. `PASSPORT`. */
    var category: String = "",
    var fileName: String = "",
)
