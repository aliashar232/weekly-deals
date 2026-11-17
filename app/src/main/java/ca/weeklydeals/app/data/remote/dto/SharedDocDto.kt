package ca.weeklydeals.app.data.remote.dto

/**
 * `sharedDocs/{id}` (design doc 3.3.3.d): metadata for a document the survivor shared.
 * Local files use the vault's Tink key; shared copies use an independent AES-GCM file key
 * wrapped for the authorized support-case admin. Storage receives only ciphertext at
 * [storagePath] (`shared/{ownerUid}/{docId}`). Readable by the owner and [allowedUids].
 * Properties are `var` with defaults so Firestore's `toObject` can build and fill it.
 */
@com.google.firebase.firestore.IgnoreExtraProperties
data class SharedDocDto(
    var ownerUid: String = "",
    var allowedUids: List<String> = emptyList(),
    var storagePath: String = "",
    /** A local `DocCategory` name, e.g. `PASSPORT`. */
    var category: String = "",
    var fileName: String = "",
    var mimeType: String = "",
    var caseId: String = "",
    var wrappedKey: String = "",
    /** Paired trusted contact uid to the file key wrapped for that contact (29.3). */
    var trustedKeys: Map<String, String> = emptyMap(),
)
