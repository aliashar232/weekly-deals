package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Metadata for an encrypted vault document (design doc 3.3.3.c); the bytes live at `encryptedPath`. */
@Entity(tableName = "documents", indices = [Index("createdAt")])
data class DocumentEntity(
    @PrimaryKey val id: String,
    val category: DocCategory = DocCategory.OTHER,
    val fileName: String,
    val mimeType: String,
    val encryptedPath: String,
    val sha256: String,
    val sizeBytes: Long,
    val shared: Boolean = false,
    val createdAt: Long,
    @androidx.room.ColumnInfo(defaultValue = "0") val sensitive: Boolean = false,
)
