package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The single Tink AEAD keyset that encrypts vault documents (design doc 3.3.3.c).
 *
 * It lives inside the SQLCipher database, so it is protected by the PIN-derived database key
 * like every other row. There is only ever one row, with id [SINGLETON_ID]. This is a plain
 * class rather than a data class so the secret bytes are never compared or printed by value.
 */
@Entity(tableName = "document_keyset")
public class DocumentKeysetEntity(
    @PrimaryKey public val id: Int = SINGLETON_ID,
    public val keyset: ByteArray,
) {
    public companion object {
        public const val SINGLETON_ID: Int = 1
    }
}
