package ca.weeklydeals.app.data.local

import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import java.security.MessageDigest
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Result of verifying the hash chain over stored notes/incidents in creation order. */
sealed interface ChainVerification {
    /** All [verifiedCount] entries match their stored hashes and links. */
    data class Intact(
        val verifiedCount: Int,
        val finalChainHash: String,
    ) : ChainVerification

    /**
     * Entry at 1-based [firstBrokenIndex] (with [entryId]) did not match its expected chain link
     * or content hash.
     */
    data class Broken(
        val firstBrokenIndex: Int,
        val entryId: String,
        val totalCount: Int,
        val finalChainHash: String,
    ) : ChainVerification
}

/**
 * Tamper-evident SHA-256 hash chain for journal notes and incident records (#93).
 *
 * Each entry's hash is `SHA-256(createdAtIso8601 | previousChainHash | canonicalContent)` starting
 * from [GENESIS_HASH]. When an existing entry is edited, its [NoteEntity.originalHash] stays
 * intact so subsequent entries remain linked, while [NoteEntity.editedAtIso] and
 * [NoteEntity.chainHash] record the edit timestamp and new content hash.
 */
object NoteHashChain {
    const val GENESIS_HASH: String = "WEEKLYDEALS-GENESIS-V1"

    fun formatIso(epochMillis: Long): String =
        DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(epochMillis))

    fun canonicalContent(type: NoteType, title: String, body: String): String =
        canonicalContent(type.name, title, body)

    fun canonicalContent(typeName: String, title: String, body: String): String {
        val normTitle = title.replace("\r\n", "\n")
        val normBody = body.replace("\r\n", "\n")
        return "$typeName\u001F${normTitle.length}:$normTitle\u001F${normBody.length}:$normBody"
    }

    fun computeHash(timestampIso: String, previousChainHash: String, canonicalContent: String): String {
        val input = "$timestampIso|$previousChainHash|$canonicalContent"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    fun shortHash(chainHash: String): String = chainHash.take(12)

    /**
     * Verifies [entries] in chronological creation order (`createdAt ASC, id ASC`).
     * Returns [ChainVerification.Intact] when empty or every entry matches, or
     * [ChainVerification.Broken] naming the first mismatched 1-based entry.
     */
    fun verifyChain(entries: List<NoteEntity>): ChainVerification {
        if (entries.isEmpty()) {
            return ChainVerification.Intact(verifiedCount = 0, finalChainHash = GENESIS_HASH)
        }
        val ordered = entries.sortedWith(compareBy<NoteEntity> { it.createdAt }.thenBy { it.id })
        val finalHash = ordered.last().chainHash.ifEmpty { GENESIS_HASH }
        var expectedPrev = GENESIS_HASH

        ordered.forEachIndexed { index, note ->
            val position = index + 1
            val expectedCreatedIso = formatIso(note.createdAt)
            if (note.createdAtIso != expectedCreatedIso ||
                note.previousChainHash != expectedPrev ||
                note.originalHash.isEmpty() ||
                note.chainHash.isEmpty()
            ) {
                return ChainVerification.Broken(
                    firstBrokenIndex = position,
                    entryId = note.id,
                    totalCount = ordered.size,
                    finalChainHash = finalHash,
                )
            }

            val canonical = canonicalContent(note.type, note.title, note.body)
            val expectedHash = if (note.editedAtIso == null) {
                val createdHash = computeHash(note.createdAtIso, note.previousChainHash, canonical)
                if (note.originalHash != createdHash) {
                    return ChainVerification.Broken(
                        firstBrokenIndex = position,
                        entryId = note.id,
                        totalCount = ordered.size,
                        finalChainHash = finalHash,
                    )
                }
                createdHash
            } else {
                computeHash(note.editedAtIso, note.originalHash, canonical)
            }

            if (note.chainHash != expectedHash) {
                return ChainVerification.Broken(
                    firstBrokenIndex = position,
                    entryId = note.id,
                    totalCount = ordered.size,
                    finalChainHash = finalHash,
                )
            }
            expectedPrev = note.originalHash
        }

        return ChainVerification.Intact(verifiedCount = ordered.size, finalChainHash = finalHash)
    }
}
