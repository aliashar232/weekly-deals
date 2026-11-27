package ca.weeklydeals.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A journal note or security event (design doc 3.3.3.c). `createdAt` is written once on insert
 * and never changed afterwards (backlog #27); see `NoteDao.updateContent`.
 */
@Entity(tableName = "notes", indices = [Index("createdAt")])
data class NoteEntity(
    @PrimaryKey val id: String,
    val type: NoteType = NoteType.NOTE,
    val title: String = "",
    val body: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val shared: Boolean = false,
    val createdAtIso: String = "",
    val previousChainHash: String = "",
    val originalHash: String = "",
    val chainHash: String = "",
    val editedAtIso: String? = null,
)
